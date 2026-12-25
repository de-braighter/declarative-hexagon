import { readFileSync } from "node:fs";
import { Document, isAlias, isMap, isScalar, isSeq, type Node, parseAllDocuments } from "yaml";
import { bigDecimalTextOf, doubleTextOf } from "./decimal-text.ts";
import { noteIntegerText } from "./integer-texts.ts";
import type { Json, JsonObject } from "./json.ts";
import { noteWritten, objectOfMembers } from "./written.ts";
import { hasAliases } from "./yaml-aliases.ts";
import { integerOf, isDecimal, plainValueOf, UnreadableScalar } from "./yaml-scalar.ts";
import { breaksBeyondAscii, holdsAliasKeys, holdsTags } from "./yaml-versions.ts";

/** A file that cannot be read as YAML, or that holds a key twice at one place. Only its text is known. */
export class Unreadable extends Error {
  override readonly name = "Unreadable";
}

/** How a file is read, as the Java build reads files of its kind. */
export interface Reading {
  /** Whether a key twice at one place refuses the file; otherwise the last one counts. */
  readonly isStrict: boolean;
  /** Whether an alias stands for what its anchor holds; otherwise for the anchor's name, as Jackson reads it. */
  readonly expandsAliases: boolean;
  /** Whether a decimal is a BigDecimal, as Jackson holds it with USE_BIG_DECIMAL_FOR_FLOATS; otherwise a double. */
  readonly holdsDecimalsExactly: boolean;
  /**
   * Whether a tag, such as !!str, an alias as a key, or a line broken by U+0085, U+2028 or U+2029 refuses the file,
   * which the readers of YAML 1.1 and 1.2 read apart and the Java build refuses for that reason.
   */
  readonly refusesWhatVersionsReadApart?: boolean;
}

/** A contract of OpenAPI: strict, and an alias stands for what it names. */
export const CONTRACT: Reading = { isStrict: true, expandsAliases: true, holdsDecimalsExactly: true };
/** A weave file: strict, and an alias is the name of its anchor. */
export const WEAVE: Reading = { isStrict: true, expandsAliases: false, holdsDecimalsExactly: true };
/** A contract of AsyncAPI: of a key twice the last counts, and an alias is the name of its anchor. */
export const MESSAGES: Reading = { isStrict: false, expandsAliases: false, holdsDecimalsExactly: false };

/** Reads a YAML or JSON file, or throws Unreadable. */
export const yamlOf = (file: string, reading: Reading = CONTRACT): Json => {
  let text: string;
  try {
    text = readFileSync(file, "utf8");
  } catch {
    throw new Unreadable(`${file}: the file cannot be read`);
  }
  return yamlOfText(text, file, reading);
};

export const yamlOfText = (text: string, file: string, reading: Reading = CONTRACT): Json => {
  if (reading.refusesWhatVersionsReadApart === true && breaksBeyondAscii(text)) {
    throw new Unreadable(`${file}: a line breaks at a sign that YAML 1.1 and 1.2 read apart`);
  }
  const document = firstDocumentOf(text, reading);
  if (document.errors.length > 0) {
    throw new Unreadable(`${file}: ${document.errors.map((error) => error.message).join("; ")}`);
  }
  if (reading.refusesWhatVersionsReadApart === true && (holdsTags(document) || holdsAliasKeys(document))) {
    throw new Unreadable(`${file}: a tag or an alias as a key, which the readers of YAML read apart`);
  }
  try {
    return jsonOf({ document, reading, file, around: new Set() }, document.contents);
  } catch (error) {
    if (error instanceof UnreadableScalar) {
      throw new Unreadable(`${file}: ${error.message}`);
    }
    throw error;
  }
};

/** The first document of the text: Jackson reads one tree and stops after it, so what follows is never read. */
const firstDocumentOf = (text: string, reading: Reading): Document => {
  const documents = parseAllDocuments(text, {
    schema: "failsafe",
    uniqueKeys: reading.isStrict,
    prettyErrors: false,
  });
  const [first] = Array.isArray(documents) ? documents : [];
  return first ?? new Document(null, { schema: "failsafe" });
};

interface Walk {
  readonly document: Document;
  readonly reading: Reading;
  readonly file: string;
  /** The collections being read, so that an alias to something around it is seen. */
  readonly around: Set<Node>;
}

const jsonOf = (walk: Walk, node: unknown): Json => {
  if (isAlias(node)) {
    return walk.reading.expandsAliases ? jsonOf(walk, node.resolve(walk.document)) : node.source;
  }
  if (isScalar(node)) {
    const text = String(node.value);
    return node.type === "PLAIN" ? plainValueOf(text) : text;
  }
  if (isMap(node) || isSeq(node)) {
    return collectionOf(walk, node);
  }
  return null;
};

const collectionOf = (walk: Walk, node: Node): Json => {
  if (walk.around.has(node)) {
    throw new Unreadable(`${walk.file}: an alias stands for something around it`);
  }
  walk.around.add(node);
  const json = isSeq(node) ? listOf(walk, node.items) : objectOf(walk, node);
  walk.around.delete(node);
  return json;
};

const listOf = (walk: Walk, items: readonly unknown[]): readonly Json[] => {
  const list = items.map((item) => jsonOf(walk, item));
  const decimalTexts = new Map<string, string>();
  for (const [position, item] of items.entries()) {
    noteDecimal(walk, decimalTexts, String(position), item);
  }
  noteWritten(list, { names: [], decimalTexts });
  for (const [position, item] of items.entries()) {
    noteInteger(walk, list, String(position), item);
  }
  return list;
};

/**
 * A key stays the text it is written as, unless an alias made the Java build resolve the whole file. The names
 * keep the order of the file, and of a key twice the last value counts at the place of the first.
 */
const objectOf = (walk: Walk, node: Node): JsonObject => {
  const valuesByName = new Map<string, Json>();
  const nodesByName = new Map<string, unknown>();
  const decimalTexts = new Map<string, string>();
  for (const pair of isMap(node) ? node.items : []) {
    const name = nameOf(walk, pair.key);
    if (walk.reading.isStrict && valuesByName.has(name)) {
      throw new Unreadable(`${walk.file}: has '${name}' twice at the same place`);
    }
    valuesByName.set(name, jsonOf(walk, pair.value));
    nodesByName.set(name, pair.value);
    decimalTexts.delete(name);
    noteDecimal(walk, decimalTexts, name, pair.value);
  }
  const object = objectOfMembers([...valuesByName]);
  noteWritten(object, { names: [...valuesByName.keys()], decimalTexts });
  for (const [name, node] of nodesByName) {
    noteInteger(walk, object, name, node);
  }
  return object;
};

/** Notes the text that Java gives a decimal, which the number of JavaScript cannot tell from a whole one. */
const noteDecimal = (walk: Walk, decimalTexts: Map<string, string>, key: string, node: unknown): void => {
  const text = decimalTextOf(walk, node);
  if (text !== undefined) {
    decimalTexts.set(key, text);
  }
};

/** Notes the digits of a whole number that the number of JavaScript cannot hold. */
const noteInteger = (walk: Walk, holder: object, key: string, node: unknown): void => {
  const real = realOf(walk, node);
  const integer = isScalar(real) && real.type === "PLAIN" ? integerOf(String(real.value)) : undefined;
  if (integer !== undefined && !Number.isSafeInteger(Number(integer))) {
    noteIntegerText(holder, key, String(integer));
  }
};

/** What an alias stands for, where the Java build expands it. */
const realOf = (walk: Walk, node: unknown): unknown =>
  isAlias(node) && walk.reading.expandsAliases ? node.resolve(walk.document) : node;

/** The text that Java gives a plain scalar written as a decimal, also one that an expanded alias stands for. */
const decimalTextOf = (walk: Walk, node: unknown): string | undefined => {
  const real = realOf(walk, node);
  if (!isScalar(real) || real.type !== "PLAIN" || !isDecimal(String(real.value))) {
    return undefined;
  }
  const literal = String(real.value).replaceAll("_", "");
  return walk.reading.holdsDecimalsExactly ? bigDecimalTextOf(literal) : doubleTextOf(Number(literal));
};

/** A key as Java names it: in a file it resolves node by node, a key written as 100.0 is named 1E+2. */
const nameOf = (walk: Walk, key: unknown): string => {
  if (walk.reading.expandsAliases && hasAliases(walk.document)) {
    const value = jsonOf(walk, key);
    return decimalTextOf(walk, key) ?? (value === null ? "null" : String(value));
  }
  if (isMap(key) || isSeq(key)) {
    // Jackson names a member by a text, so it refuses a key that is a list or a mapping.
    throw new UnreadableScalar("a key must be a single value, not a list or a mapping");
  }
  return isScalar(key) ? String(key.value) : String(jsonOf(walk, key));
};

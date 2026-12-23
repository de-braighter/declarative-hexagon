import { readFileSync } from "node:fs";
import { type Document, isAlias, isMap, isScalar, isSeq, type Node, parseDocument, visit } from "yaml";
import type { Json, JsonObject } from "./json.ts";
import { plainValueOf, UnreadableScalar } from "./yaml-scalar.ts";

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
}

/** A contract of OpenAPI: strict, and an alias stands for what it names. */
export const CONTRACT: Reading = { isStrict: true, expandsAliases: true };
/** A weave file: strict, and an alias is the name of its anchor. */
export const WEAVE: Reading = { isStrict: true, expandsAliases: false };
/** A contract of AsyncAPI: of a key twice the last counts, and an alias is the name of its anchor. */
export const MESSAGES: Reading = { isStrict: false, expandsAliases: false };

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
  const document = parseDocument(text, {
    schema: "failsafe",
    uniqueKeys: reading.isStrict,
    prettyErrors: false,
  });
  if (document.errors.length > 0) {
    throw new Unreadable(`${file}: ${document.errors.map((error) => error.message).join("; ")}`);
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
  const json = isSeq(node) ? node.items.map((item) => jsonOf(walk, item)) : objectOf(walk, node);
  walk.around.delete(node);
  return json;
};

/** A key stays the text it is written as, unless an alias made the Java build resolve the whole file. */
const objectOf = (walk: Walk, node: Node): JsonObject => {
  const object: Record<string, Json> = {};
  for (const pair of isMap(node) ? node.items : []) {
    const name = nameOf(walk, pair.key);
    if (walk.reading.isStrict && Object.hasOwn(object, name)) {
      throw new Unreadable(`${walk.file}: has '${name}' twice at the same place`);
    }
    object[name] = jsonOf(walk, pair.value);
  }
  return object;
};

const nameOf = (walk: Walk, key: unknown): string => {
  if (walk.reading.expandsAliases && hasAliases(walk.document)) {
    const value = jsonOf(walk, key);
    return value === null ? "null" : String(value);
  }
  return isScalar(key) ? String(key.value) : String(jsonOf(walk, key));
};

const aliasesByDocument = new WeakMap<Document, boolean>();

/** Whether the document holds an alias anywhere, which makes the Java build read it node by node. */
const hasAliases = (document: Document): boolean => {
  const known = aliasesByDocument.get(document);
  if (known !== undefined) {
    return known;
  }
  let isFound = false;
  visit(document, {
    Alias: () => {
      isFound = true;
      return visit.BREAK;
    },
  });
  aliasesByDocument.set(document, isFound);
  return isFound;
};

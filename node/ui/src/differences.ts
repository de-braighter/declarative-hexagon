import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import {
  type ApplicationFile,
  isDecimal,
  type Json,
  type JsonObject,
  Unreadable,
  yamlOfText,
} from "@de-braighter/hexagon-core";
import { depthOf, MAX_DEPTH } from "./depth.ts";
import { mistakesOf } from "./schema-check.ts";
import { holdsSignsApart } from "./ui-signs.ts";

/** The schema of ui.yaml, which every build shares. */
const SCHEMA_FILE = fileURLToPath(new URL("../../../schema/ui.schema.json", import.meta.url));

/**
 * As Java reads ui.yaml: a key twice refuses it, an alias is its anchor's name, a decimal is a double, and a tag,
 * an alias as a key or a line break beyond ASCII refuses it.
 */
const UI_READING = {
  isStrict: true,
  expandsAliases: false,
  holdsDecimalsExactly: false,
  refusesWhatVersionsReadApart: true,
};

/** What the file of the application says, and the mistakes of its form, each with its place. */
export interface Differences {
  readonly differences: Json;
  readonly problems: readonly string[];
}

const NONE: JsonObject = {};

const NO_YAML = "ui: the file cannot be read as YAML";

/** Java decodes the file strictly, so a byte that is no UTF-8 refuses it; a mark of the order of bytes stays a sign. */
const UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

/**
 * The differences that ui.yaml names, or none without the file. The mistakes of its form come sorted, as the Java
 * build sorts them. The words of a reader of YAML are its own, so a file that is no YAML is named alike in both.
 */
export const differencesOf = (file: ApplicationFile | undefined): Differences => {
  if (file === undefined) {
    return { differences: NONE, problems: [] };
  }
  let bytes: Uint8Array;
  try {
    bytes = file.files.bytesOf(file.path);
  } catch {
    return { differences: NONE, problems: ["ui: the file cannot be read"] };
  }
  let text: string;
  try {
    text = UTF8.decode(bytes);
  } catch {
    return { differences: NONE, problems: [NO_YAML] };
  }
  if (holdsSignsApart(text)) {
    return { differences: NONE, problems: [NO_YAML] };
  }
  if (isWithoutContent(text)) {
    return { differences: NONE, problems: [] };
  }
  let differences: Json;
  try {
    differences = yamlOfText(text, file.path, UI_READING);
  } catch (error) {
    if (error instanceof Unreadable) {
      return { differences: NONE, problems: [NO_YAML] };
    }
    throw error;
  }
  if (differences === null) {
    return { differences: NONE, problems: [] };
  }
  if (depthOf(differences) > MAX_DEPTH) {
    return { differences: NONE, problems: [NO_YAML] };
  }
  const isDecimalRoot = typeof differences === "number" && isDecimal(rootScalarOf(text));
  const problems = mistakesOf(schemaOf(), differences, isDecimalRoot).map((mistake) => `ui: ${mistake}`);
  return { differences, problems: problems.sort() };
};

/** A line that holds no value: white space, a comment, or a mark where a document starts or ends. */
const EMPTY_LINE = /^(?:---|\.\.\.)?[ \t]*(?:#.*)?$/;

/** Whether a file holds no value at all, which Jackson reads as no tree, so there are no differences. */
const isWithoutContent = (text: string): boolean =>
  text.split(/\r\n|\r|\n/).every((line) => EMPTY_LINE.test(line));

/**
 * The text of a file that holds a single number, without comments and marks: only a holder knows whether a value
 * was written as a decimal, and the whole file has none.
 */
const rootScalarOf = (text: string): string =>
  (text.split(/\r\n|\r|\n/).find((line) => !EMPTY_LINE.test(line)) ?? "")
    .replace(/^---\s*/, "")
    .replace(/\s#.*$/, "")
    .trim();

let schema: JsonObject | undefined;

const schemaOf = (): JsonObject => {
  if (schema === undefined) {
    // The schema is a file of this repository, which networknt reads in the Java build.
    schema = JSON.parse(readFileSync(SCHEMA_FILE, "utf8")) as JsonObject;
  }
  return schema;
};

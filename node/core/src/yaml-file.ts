import { readFileSync } from "node:fs";
import { parseDocument } from "yaml";
import type { Json } from "./json.ts";

/** A file that cannot be read as YAML, or that holds a key twice at one place. Only its text is known. */
export class Unreadable extends Error {
  override readonly name = "Unreadable";
}

/**
 * Reads a YAML or JSON file. A key twice at one place is refused, and an alias is put in the place of what it
 * stands for, as the Java build reads a contract.
 */
export const yamlOf = (file: string): Json => yamlOfFile(file, true);

/** Reads a file as the Java build reads an AsyncAPI contract: of a key twice at one place, the last one counts. */
export const lenientYamlOf = (file: string): Json => yamlOfFile(file, false);

const yamlOfFile = (file: string, isStrict: boolean): Json => {
  let text: string;
  try {
    text = readFileSync(file, "utf8");
  } catch {
    throw new Unreadable(`${file}: the file cannot be read`);
  }
  return yamlOfText(text, file, isStrict);
};

export const yamlOfText = (text: string, file: string, isStrict = true): Json => {
  const document = parseDocument(text, { uniqueKeys: isStrict, prettyErrors: false });
  if (document.errors.length > 0) {
    throw new Unreadable(`${file}: ${document.errors.map((error) => error.message).join("; ")}`);
  }
  return jsonOf(document.toJS({ maxAliasCount: -1 }), file, new Set());
};

/**
 * A value of YAML as JSON. The core schema of YAML 1.2 gives only JSON's own values. An alias that stands for
 * something around it would never end, and the Java build refuses it alike.
 */
const jsonOf = (value: unknown, file: string, around: Set<object>): Json => {
  if (
    value === null ||
    typeof value === "boolean" ||
    typeof value === "number" ||
    typeof value === "string"
  ) {
    return value;
  }
  if (typeof value !== "object") {
    throw new Unreadable(`${file}: holds a value that JSON cannot hold`);
  }
  if (around.has(value)) {
    throw new Unreadable(`${file}: an alias stands for something around it`);
  }
  around.add(value);
  const json = Array.isArray(value)
    ? value.map((element) => jsonOf(element, file, around))
    : Object.fromEntries(Object.entries(value).map(([name, member]) => [name, jsonOf(member, file, around)]));
  around.delete(value);
  return json;
};

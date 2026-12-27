import { isDecimalAt, isList, isObject, type Json, textOfJson, valueAt } from "@de-braighter/hexagon-core";
import type { ErrorObject } from "ajv";
import { formatWordsOf } from "./format-words.ts";

/** The words of networknt 1.5.9 for each keyword of JSON Schema whose words the Node.js build copies. */
export type Words = (mistake: ErrorObject, value: Json) => string | undefined;

export const paramOf = (mistake: ErrorObject, name: string): unknown =>
  // ajv types the parameters of a mistake by its keyword; read as a record they are only looked at.
  (mistake.params as Record<string, unknown>)[name];

const schemaTextOf = (mistake: ErrorObject): string => schemaValueTextOf(mistake.schema);

/** A value of the schema as networknt names it: a text as itself, anything else as Jackson writes it. */
const schemaValueTextOf = (value: unknown): string =>
  typeof value === "string"
    ? value
    : textOfJson(value as Json /* the schema is JSON, read by the contract's reader */);

const additionalWordsOf: Words = (mistake) =>
  `property '${String(paramOf(mistake, "additionalProperty"))}' is not defined in the schema and the schema does not allow additional properties`;

const unevaluatedWordsOf: Words = (mistake) =>
  `property '${String(paramOf(mistake, "unevaluatedProperty"))}' is not evaluated and the schema does not allow unevaluated properties`;

const typeWordsOf: Words = (mistake, value) =>
  `${foundTypeOf(value, mistake.instancePath)} found, ${expectedTypeOf(paramOf(mistake, "type"))} expected`;

const itemsWordsOf =
  (bound: string): Words =>
  (mistake, value) =>
    `must have ${bound} ${schemaTextOf(mistake)} items but found ${sizeAt(value, mistake)}`;

const COMPOSITES: ReadonlySet<string> = new Set([
  "if",
  "then",
  "else",
  "anyOf",
  "oneOf",
  "allOf",
  "not",
  "$ref",
  "propertyNames",
]);

export const WORDS_BY_KEYWORD: ReadonlyMap<string, Words> = new Map<string, Words>([
  ["required", (mistake) => `required property '${String(paramOf(mistake, "missingProperty"))}' not found`],
  ["additionalProperties", additionalWordsOf],
  ["unevaluatedProperties", unevaluatedWordsOf],
  ["enum", (mistake) => `does not have a value in the enumeration ${enumerationTextOf(mistake.schema)}`],
  ["const", (mistake) => `must be the constant value '${schemaTextOf(mistake)}'`],
  ["type", typeWordsOf],
  ["maxLength", (mistake) => `must be at most ${schemaTextOf(mistake)} characters long`],
  ["minLength", (mistake) => `must be at least ${schemaTextOf(mistake)} characters long`],
  ["maximum", (mistake) => `must have a maximum value of ${schemaTextOf(mistake)}`],
  ["minimum", (mistake) => `must have a minimum value of ${schemaTextOf(mistake)}`],
  ["exclusiveMaximum", (mistake) => `must have an exclusive maximum value of ${schemaTextOf(mistake)}`],
  ["exclusiveMinimum", (mistake) => `must have an exclusive minimum value of ${schemaTextOf(mistake)}`],
  ["multipleOf", (mistake) => `must be multiple of ${schemaTextOf(mistake)}`],
  ["maxItems", itemsWordsOf("at most")],
  ["minItems", itemsWordsOf("at least")],
  ["maxProperties", (mistake) => `must have at most ${schemaTextOf(mistake)} properties`],
  ["minProperties", (mistake) => `must have at least ${schemaTextOf(mistake)} properties`],
  ["uniqueItems", () => "must have only unique items in the array"],
  ["pattern", (mistake) => `does not match the regex pattern ${schemaTextOf(mistake)}`],
  ["format", (mistake) => formatWordsOf(String(mistake.schema))],
  ...[...COMPOSITES].map((keyword): readonly [string, Words] => [keyword, () => undefined]),
]);

const enumerationTextOf = (values: unknown): string =>
  `[${(Array.isArray(values) ? values : []).map((value: Json) => textOfJson(value)).join(", ")}]`;

/** ajv joins the types with a comma; networknt lists more than one in brackets. */
const expectedTypeOf = (types: unknown): string => {
  const names = String(types).split(",");
  return names.length > 1 ? `[${names.join(", ")}]` : names.join("");
};

const sizeAt = (value: Json, mistake: ErrorObject): number => {
  const found = valueAt(value, mistake.instancePath);
  return isList(found) ? found.length : 0;
};

/** The type of the value at the place, as networknt names it: a decimal is a number, even if it is whole. */
const foundTypeOf = (root: Json, pointer: string): string => {
  const found = valueAt(root, pointer);
  if (found === null || found === undefined) {
    return "null";
  }
  if (isList(found)) {
    return "array";
  }
  if (isObject(found)) {
    return "object";
  }
  if (typeof found !== "number") {
    return typeof found;
  }
  const last = pointer.lastIndexOf("/");
  const holder = valueAt(root, pointer.slice(0, last));
  const key = pointer
    .slice(last + 1)
    .replaceAll("~1", "/")
    .replaceAll("~0", "~");
  return Number.isInteger(found) && !isDecimalAt(holder, key) ? "integer" : "number";
};

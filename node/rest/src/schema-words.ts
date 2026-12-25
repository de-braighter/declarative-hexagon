import {
  isDecimalAt,
  isList,
  isObject,
  type Json,
  type JsonObject,
  valueAt,
} from "@de-braighter/hexagon-core";
import { textOfJson } from "@de-braighter/hexagon-flow";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import { formatWordsOf } from "./format-words.ts";
import { formatsByName } from "./formats.ts";

/**
 * One mistake of a value against a schema in the words of the Java build's validator, networknt 1.5.9: where it lies
 * as a JSON pointer, and what it says. Its keyword and its depth decide what the Java build makes of it.
 */
export interface SchemaMistake {
  /** The keyword of JSON Schema that the value breaks, such as required. */
  readonly keyword: string;
  /** How many steps below the value the mistake lies: a missing or unknown property counts as a step of its own. */
  readonly depth: number;
  readonly message: string;
}

/** A judge of values against one schema, which answers every mistake. */
export type JudgeOfSchema = (value: Json) => readonly SchemaMistake[];

/** Verbose, so that each mistake carries the value of its keyword, which networknt's words name. */
const judges = new Ajv2020({
  allErrors: true,
  verbose: true,
  strict: false,
  ownProperties: true,
  logger: false,
  formats: formatsByName,
});

/**
 * How networknt writes the place of a mistake: as a JSON pointer, as Java's rows are judged, or in its older form
 * `$.name[0]`, as its default configuration writes it for a file of migrations.
 */
export const PathStyle = { pointer: "pointer", legacy: "legacy" } as const;
export type PathStyle = (typeof PathStyle)[keyof typeof PathStyle];

export const judgeOfSchema = (schema: JsonObject, style: PathStyle = PathStyle.pointer): JudgeOfSchema => {
  const validate: ValidateFunction = judges.compile(schema);
  return (value) =>
    validate(value)
      ? []
      : (validate.errors ?? []).flatMap((mistake) => schemaMistakesOf(mistake, value, style));
};

const schemaMistakesOf = (mistake: ErrorObject, value: Json, style: PathStyle): readonly SchemaMistake[] => {
  const words = namedWordsOf(mistake, wordsOf(mistake, value));
  if (words === undefined) {
    return [];
  }
  const property = namedPropertyOf(mistake);
  const steps = mistake.instancePath === "" ? 0 : mistake.instancePath.split("/").length - 1;
  return [
    {
      keyword: mistake.keyword,
      depth: steps + (property === undefined ? 0 : 1),
      message: `${style === PathStyle.pointer ? mistake.instancePath : legacyPathOf(value, mistake.instancePath)}: ${words}`,
    },
  ];
};

/** A mistake of the name of a property, which ajv reports at the object, names the property first. */
const namedWordsOf = (mistake: ErrorObject, words: string | undefined): string | undefined =>
  words === undefined || mistake.propertyName === undefined
    ? words
    : `property '${mistake.propertyName}' name is not valid: ${words}`;

/** The place in networknt's older form: a member as .name, an element of a list as [position]. */
const legacyPathOf = (root: Json, pointer: string): string => {
  let path = "$";
  let at: Json | undefined = root;
  for (const step of pointer === "" ? [] : pointer.slice(1).split("/")) {
    const name = step.replaceAll("~1", "/").replaceAll("~0", "~");
    path += isList(at) ? `[${name}]` : `.${name}`;
    at = valueAt(at, `/${step}`);
  }
  return path;
};

/** The words of networknt for each keyword, or undefined for one that ajv reports beside the mistakes inside it. */
const wordsOf = (mistake: ErrorObject, value: Json): string | undefined => {
  const words = WORDS_BY_KEYWORD.get(mistake.keyword);
  return words === undefined ? undefined : words(mistake, value);
};

type Words = (mistake: ErrorObject, value: Json) => string | undefined;

const paramOf = (mistake: ErrorObject, name: string): unknown =>
  // ajv types the parameters of a mistake by its keyword; read as a record they are only looked at.
  (mistake.params as Record<string, unknown>)[name];

const schemaTextOf = (mistake: ErrorObject): string => schemaValueTextOf(mistake.schema);

/** A value of the schema as networknt names it: a text as itself, anything else as Jackson writes it. */
const schemaValueTextOf = (value: unknown): string =>
  typeof value === "string"
    ? value
    : textOfJson(value as Json /* the schema is JSON, read by the contract's reader */);

const COMPOSITES: ReadonlySet<string> = new Set([
  "if",
  "then",
  "else",
  "anyOf",
  "oneOf",
  "allOf",
  "not",
  "$ref",
]);

const WORDS_BY_KEYWORD: ReadonlyMap<string, Words> = new Map<string, Words>([
  ["required", (mistake) => `required property '${String(paramOf(mistake, "missingProperty"))}' not found`],
  [
    "additionalProperties",
    (mistake) =>
      `property '${String(paramOf(mistake, "additionalProperty"))}' is not defined in the schema and the schema does not allow additional properties`,
  ],
  ["enum", (mistake) => `does not have a value in the enumeration ${enumerationTextOf(mistake.schema)}`],
  ["const", (mistake) => `must be the constant value '${schemaTextOf(mistake)}'`],
  [
    "type",
    (mistake, value) =>
      `${foundTypeOf(value, mistake.instancePath)} found, ${expectedTypeOf(paramOf(mistake, "type"))} expected`,
  ],
  ["maxLength", (mistake) => `must be at most ${schemaTextOf(mistake)} characters long`],
  ["minLength", (mistake) => `must be at least ${schemaTextOf(mistake)} characters long`],
  ["maximum", (mistake) => `must have a maximum value of ${schemaTextOf(mistake)}`],
  ["minimum", (mistake) => `must have a minimum value of ${schemaTextOf(mistake)}`],
  ["exclusiveMaximum", (mistake) => `must have an exclusive maximum value of ${schemaTextOf(mistake)}`],
  ["exclusiveMinimum", (mistake) => `must have an exclusive minimum value of ${schemaTextOf(mistake)}`],
  ["multipleOf", (mistake) => `must be multiple of ${schemaTextOf(mistake)}`],
  [
    "maxItems",
    (mistake, value) =>
      `must have at most ${schemaTextOf(mistake)} items but found ${sizeAt(value, mistake)}`,
  ],
  [
    "minItems",
    (mistake, value) =>
      `must have at least ${schemaTextOf(mistake)} items but found ${sizeAt(value, mistake)}`,
  ],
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

const namedPropertyOf = (mistake: ErrorObject): string | undefined => {
  const named = paramOf(mistake, "missingProperty") ?? paramOf(mistake, "additionalProperty");
  return typeof named === "string" ? named : undefined;
};

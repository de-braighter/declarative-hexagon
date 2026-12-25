import { isList, type Json, type JsonObject, valueAt } from "@de-braighter/hexagon-core";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import { formatsByName } from "./formats.ts";
import { paramOf, WORDS_BY_KEYWORD } from "./keyword-words.ts";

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
const validatorOf = (): Ajv2020 =>
  new Ajv2020({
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

/** Each judge compiles on its own validator, as the Java build makes a schema each time, so an $id never meets itself. */
export const judgeOfSchema = (schema: JsonObject, style: PathStyle = PathStyle.pointer): JudgeOfSchema => {
  const validate: ValidateFunction = validatorOf().compile(schema);
  return (value) => (validate(value) ? [] : mistakesOf(validate.errors ?? [], value, style));
};

/**
 * A value that breaks only a composite, such as not, or oneOf with two branches that hold, still breaks the schema:
 * its first mistake stands in ajv's words, since networknt's are not copied for it.
 */
const mistakesOf = (
  errors: readonly ErrorObject[],
  value: Json,
  style: PathStyle,
): readonly SchemaMistake[] => {
  const mistakes = errors.flatMap((mistake) => schemaMistakesOf(mistake, value, style));
  const [first] = errors;
  return mistakes.length > 0 || first === undefined
    ? mistakes
    : [mistakeOf(first, value, style, ajvWordsOf(first))];
};

const schemaMistakesOf = (mistake: ErrorObject, value: Json, style: PathStyle): readonly SchemaMistake[] => {
  const words = namedWordsOf(mistake, wordsOf(mistake, value));
  return words === undefined ? [] : [mistakeOf(mistake, value, style, words)];
};

const mistakeOf = (mistake: ErrorObject, value: Json, style: PathStyle, words: string): SchemaMistake => {
  const property = namedPropertyOf(mistake);
  const steps = mistake.instancePath === "" ? 0 : mistake.instancePath.split("/").length - 1;
  const place =
    style === PathStyle.pointer ? mistake.instancePath : legacyPathOf(value, mistake.instancePath);
  return {
    keyword: mistake.keyword,
    depth: steps + (property === undefined ? 0 : 1),
    message: `${place}: ${words}`,
  };
};

const ajvWordsOf = (mistake: ErrorObject): string => mistake.message ?? `breaks ${mistake.keyword}`;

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

/**
 * The words of networknt for each keyword, or undefined for a composite that ajv reports beside the mistakes inside
 * it. A keyword whose words are not copied, such as contains, stands in ajv's words.
 */
const wordsOf = (mistake: ErrorObject, value: Json): string | undefined => {
  const words = WORDS_BY_KEYWORD.get(mistake.keyword);
  return words === undefined ? ajvWordsOf(mistake) : words(mistake, value);
};

const namedPropertyOf = (mistake: ErrorObject): string | undefined => {
  const named = paramOf(mistake, "missingProperty") ?? paramOf(mistake, "additionalProperty");
  return typeof named === "string" ? named : undefined;
};

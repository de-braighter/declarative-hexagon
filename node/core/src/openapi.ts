import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import draft04 from "ajv-draft-04";
import { isDecimalAt, isList, type Json, type JsonObject, memberOf, textAt } from "./json.ts";
import { selfContainedOf } from "./references.ts";
import { SchemaType } from "./schema-type.ts";
import { yamlOf } from "./yaml-file.ts";

/** The folder of the schemas that every language shares. */
export const SCHEMA_FOLDER = join(dirname(fileURLToPath(import.meta.url)), "../../../schema");

/** Reads a contract; what it borrows from another file is put in its place, and what cannot be followed is a problem. */
export const contractOf = (file: string, problems: string[]): Json =>
  selfContainedOf(file, yamlOf(file), true, yamlOf, problems);

/** The keywords whose mistake means: a member at a place where OpenAPI does not know it. */
const UNKNOWN_HERE = new Set(["unevaluatedProperties", "additionalProperties"]);

interface Mistake {
  readonly place: readonly string[];
  readonly text: string;
}

/** What is wrong with the form of a contract, against the schema of its version, sorted as the Java build sorts. */
export const mistakesOf = (document: Json): readonly string[] => {
  const version = textAt(document, "openapi");
  const isOld = version.startsWith("3.0.");
  if (!isOld && !version.startsWith("3.1.")) {
    return [`openapi: only the versions 3.0 and 3.1 are supported, found '${version}'`];
  }
  const validate = isOld ? validatorOf30() : validatorOf31();
  validate(document);
  const mistakes = (validate.errors ?? []).map((error) => mistakeOf(document, error));
  const shown = mistakes
    // The schema repeats a mistake for everything around it.
    .filter((mistake) => !mistakes.some((other) => isAbove(mistake, other)))
    // The contract says more about this one.
    .filter((mistake) => !isSecurity(mistake.place))
    .map((mistake) => `${mistake.place.join(" ")}: ${mistake.text}`);
  return [...new Set(shown)].sort();
};

const mistakeOf = (document: Json, error: ErrorObject): Mistake => {
  const place = error.instancePath === "" ? [] : error.instancePath.slice(1).split("/").map(unescaped);
  const expected = error.keyword === "type" ? error.params.type : undefined;
  if (typeof expected === "string") {
    return { place, text: `${foundTypeOf(document, place)} found, ${expected} expected` };
  }
  const property = propertyOf(error);
  if (UNKNOWN_HERE.has(error.keyword) && property !== undefined) {
    return {
      place: [...place, property],
      text: "has no effect, because OpenAPI does not know it at this place",
    };
  }
  return { place, text: error.message ?? error.keyword };
};

/** The type of the value at a place as the Java build's validator names it: 1.0 is a number, 1 an integer. */
const foundTypeOf = (document: Json, place: readonly string[]): string => {
  const holder = place.slice(0, -1).reduce<Json | undefined>(memberOrElementOf, document);
  const key = place.at(-1) ?? "";
  const value = memberOrElementOf(holder, key);
  if (typeof value === "number") {
    return Number.isInteger(value) && !isDecimalAt(holder, key) ? SchemaType.integer : SchemaType.number;
  }
  if (value === null || value === undefined) {
    return "null";
  }
  return isList(value) ? "array" : typeof value;
};

const memberOrElementOf = (value: Json | undefined, key: string): Json | undefined =>
  isList(value) ? value[Number(key)] : memberOf(value, key);

const propertyOf = (error: ErrorObject): string | undefined => {
  const { params } = error;
  const property = "unevaluatedProperty" in params ? params.unevaluatedProperty : params.additionalProperty;
  return typeof property === "string" ? property : undefined;
};

const unescaped = (token: string): string => token.replaceAll("~1", "/").replaceAll("~0", "~");

const isAbove = (mistake: Mistake, other: Mistake): boolean =>
  other.place.length > mistake.place.length &&
  mistake.place.every((name, position) => other.place[position] === name);

const isSecurity = (place: readonly string[]): boolean =>
  (place[0] === "security" && place.length > 1) ||
  (place.length > 3 && place[0] === "paths" && place[3] === "security");

/** A schema of the folder that every language shares. */
export const schemaOf = (name: string): JsonObject => {
  const schema: unknown = JSON.parse(readFileSync(join(SCHEMA_FOLDER, name), "utf8"));
  // The schemas are files of this repository, so a parse that answers anything but an object is a broken checkout.
  return schema as JsonObject;
};

// The package is CommonJS, so its class stands under default.
const AjvDraft04 = draft04.default;

const OPTIONS = { allErrors: true, strict: false, validateFormats: false } as const;

let validator30: ValidateFunction | undefined;
let validator31: ValidateFunction | undefined;

const validatorOf30 = (): ValidateFunction => {
  const validator = validator30 ?? new AjvDraft04(OPTIONS).compile(schemaOf("openapi/3.0.json"));
  validator30 = validator;
  return validator;
};

const validatorOf31 = (): ValidateFunction => {
  const validator = validator31 ?? new Ajv2020(OPTIONS).compile(schemaOf("openapi/3.1.json"));
  validator31 = validator;
  return validator;
};

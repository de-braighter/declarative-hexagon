/** A value of JSON, as a contract or a weave file holds it once it is read. */
export type Json = null | boolean | number | string | readonly Json[] | JsonObject;

export interface JsonObject {
  readonly [name: string]: Json;
}

export const isObject = (value: Json | undefined): value is JsonObject =>
  typeof value === "object" && value !== null && !Array.isArray(value);

export const isList = (value: Json | undefined): value is readonly Json[] => Array.isArray(value);

/** The member of an object, or undefined where there is none, as Jackson's path reads a missing node. */
export const memberOf = (value: Json | undefined, name: string): Json | undefined =>
  isObject(value) && Object.hasOwn(value, name) ? value[name] : undefined;

/** The members of an object in their order, or none for anything else. */
export const membersOf = (value: Json | undefined): readonly (readonly [string, Json])[] =>
  isObject(value) ? Object.entries(value) : [];

/** The elements of a list, or none for anything else. */
export const elementsOf = (value: Json | undefined): readonly Json[] => (isList(value) ? value : []);

/**
 * The text of a scalar, as Jackson's asText gives it: a number or a boolean as its text, null as "null", and an
 * empty text for anything else. The Java build compares many members this way, so this build must too.
 */
export const textOf = (value: Json | undefined): string => {
  if (typeof value === "string") {
    return value;
  }
  if (typeof value === "number" || typeof value === "boolean") {
    return String(value);
  }
  return value === null ? "null" : "";
};

/** Whether a member holds true, as Jackson's asBoolean reads it: true, the text true, or a whole number but 0. */
export const isTrue = (value: Json | undefined): boolean =>
  value === true ||
  (typeof value === "string" && value.trim() === "true") ||
  (typeof value === "number" && Number.isInteger(value) && value !== 0);

/** The number of members of an object or elements of a list, as Jackson's size counts them. */
export const sizeOf = (value: Json | undefined): number => {
  if (isList(value)) {
    return value.length;
  }
  return isObject(value) ? Object.keys(value).length : 0;
};

/** What a JSON pointer such as /components/schemas/Task names, or undefined where nothing is. */
export const valueAt = (value: Json | undefined, pointer: string): Json | undefined => {
  if (pointer === "") {
    return value;
  }
  return pointer
    .slice(1)
    .split("/")
    .map((token) => token.replaceAll("~1", "/").replaceAll("~0", "~"))
    .reduce<Json | undefined>(stepInto, value);
};

const stepInto = (value: Json | undefined, token: string): Json | undefined =>
  isList(value) ? value[Number(token)] : memberOf(value, token);

import { integerTextAt } from "./integer-texts.ts";
import { writtenOf } from "./written.ts";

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

/** The members of an object in the order of its file, or none for anything else. */
export const membersOf = (value: Json | undefined): readonly (readonly [string, Json])[] => {
  if (!isObject(value)) {
    return [];
  }
  const { names } = writtenOf(value);
  return names.length > 0 ? names.map((name) => [name, value[name] ?? null] as const) : Object.entries(value);
};

/** The text of a member, or of an element by its position, as Jackson's asText gives it, a decimal's included. */
export const textAt = (value: Json | undefined, key: string | number): string => {
  const text = isObject(value) || isList(value) ? exactTextAt(value, String(key)) : undefined;
  if (text !== undefined) {
    return text;
  }
  return textOf(isList(value) ? value[Number(key)] : memberOf(value, String(key)));
};

/** The text of a number that a JavaScript number does not say, or undefined where it says all of it. */
const exactTextAt = (holder: object, key: string): string | undefined =>
  writtenOf(holder).decimalTexts.get(key) ?? integerTextAt(holder, key);

/** The texts of a list's elements, as Jackson's asText gives them. */
export const elementTextsOf = (value: Json | undefined): readonly string[] =>
  isList(value) ? value.map((_element, position) => textAt(value, position)) : [];

/** Whether a member holds true, as isTrue reads it; a decimal, such as 1.0, never holds true in Java. */
export const isTrueAt = (value: Json | undefined, name: string): boolean =>
  !(isObject(value) && writtenOf(value).decimalTexts.has(name)) && isTrue(memberOf(value, name));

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
  isList(value) ? value[POSITION.test(token) ? Number(token) : -1] : memberOf(value, token);

/** The position of an element in a JSON pointer. An empty one, or one such as 00, names nothing. */
const POSITION = /^(0|[1-9][0-9]*)$/;

/**
 * Whether two values are equal as Jackson's JsonNode.equals tells them: the order of an object's names does not
 * count, but a decimal is never equal to a whole number, so enum: [1.0] differs from enum: [1].
 */
export const isSameJson = (first: Json | undefined, second: Json | undefined): boolean =>
  comparableOf(first) === comparableOf(second);

const comparableOf = (value: Json | undefined): string => {
  if (isList(value)) {
    return `[${value.map((element, position) => comparableAt(value, position, element)).join(",")}]`;
  }
  if (isObject(value)) {
    const members = [...membersOf(value)].sort(([first], [second]) => (first < second ? -1 : 1));
    return `{${members.map(([name, member]) => `${JSON.stringify(name)}:${comparableAt(value, name, member)}`).join(",")}}`;
  }
  return value === undefined ? "missing" : JSON.stringify(value);
};

const comparableAt = (holder: Json, key: string | number, member: Json): string => {
  const isDecimalMember =
    (isObject(holder) || isList(holder)) && writtenOf(holder).decimalTexts.has(String(key));
  if (isDecimalMember) {
    return `decimal ${textAt(holder, key)}`;
  }
  return typeof member === "number" ? textAt(holder, key) : comparableOf(member);
};

/** Whether a member, or an element by its position, is written as a decimal, such as 1.0. */
export const isDecimalAt = (value: Json | undefined, key: string | number): boolean =>
  (isObject(value) || isList(value)) && writtenOf(value).decimalTexts.has(String(key));

/** A single text stands for a list of one, as the Java build reads it. */
export const listOfTexts = (value: Json | undefined): readonly string[] => {
  if (value === undefined || value === null) {
    return [];
  }
  return isList(value) ? elementTextsOf(value) : [textOf(value)];
};

import { isObject, type Json, type JsonObject } from "@de-braighter/hexagon-core";
import { HttpStatus, invalidProblemOf, jsonOfText, Problem } from "@de-braighter/hexagon-flow";

/** More than an item of simple values ever needs. */
export const MAX_BODY = 1 << 20;

const JSON_TYPE = "application/json";

/** The mark of the byte order that may open a text of UTF-8, which Jackson skips. */
const BYTE_ORDER_MARK = "\uFEFF";

/** @param body as far as a server reads it, so one byte too many is enough */
export const checkBody = (body: Uint8Array, type: string | undefined): void => {
  if (body.length === 0) {
    return;
  }
  if (body.length > MAX_BODY) {
    throw new Problem(HttpStatus.contentTooLarge, "The request body is too large");
  }
  if (type === undefined || type.split(";")[0]?.trim().toLowerCase() !== JSON_TYPE) {
    throw new Problem(HttpStatus.unsupportedMediaType, "The contract takes application/json");
  }
};

/** The body as a JSON object. A body that is not one is a mistake of the caller. */
export const objectOfBody = (body: Uint8Array): JsonObject => {
  const value = jsonOrUndefinedOf(new TextDecoder().decode(body));
  if (isObject(value)) {
    return value;
  }
  throw invalidProblemOf("The request body must be a JSON object");
};

/** The JSON of a text, or undefined for a text without any, as Jackson reads an empty body as missing. */
const jsonOrUndefinedOf = (text: string): Json | undefined => {
  const withoutMark = text.startsWith(BYTE_ORDER_MARK) ? text.slice(1) : text;
  if (withoutMark.trim() === "") {
    return undefined;
  }
  try {
    return jsonOfText(withoutMark);
  } catch {
    throw invalidProblemOf("The request body is not valid JSON");
  }
};

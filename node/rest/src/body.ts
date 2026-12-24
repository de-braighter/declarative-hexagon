import { isObject, type Json, type JsonObject } from "@de-braighter/hexagon-core";
import { HttpStatus, invalidProblemOf, jsonOfText, Problem } from "@de-braighter/hexagon-flow";
import { ContentType } from "./request.ts";

/** The character set of every body that the contract takes. */
const Charset = { utf8: "utf-8" } as const;

/** More than an item of simple values ever needs. */
export const MAX_BODY = 1 << 20;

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
  if (type === undefined || type.split(";")[0]?.trim().toLowerCase() !== ContentType.json) {
    throw new Problem(HttpStatus.unsupportedMediaType, "The contract takes application/json");
  }
};

/** The body as a JSON object. A body that is not one is a mistake of the caller. */
export const objectOfBody = (body: Uint8Array): JsonObject => {
  const value = jsonOrUndefinedOf(textOfBody(body));
  if (isObject(value)) {
    return value;
  }
  throw invalidProblemOf("The request body must be a JSON object");
};

/** The body as UTF-8, whatever charset its type names, as the Java build reads it. Bytes that are no UTF-8 are no JSON. */
const textOfBody = (body: Uint8Array): string => {
  try {
    return STRICT_UTF8.decode(body);
  } catch {
    throw invalidProblemOf(NOT_JSON);
  }
};

/** Keeps the mark of the byte order, which jsonOrUndefinedOf skips, and refuses a malformed sequence. */
const STRICT_UTF8 = new TextDecoder(Charset.utf8, { fatal: true, ignoreBOM: true });

const NOT_JSON = "The request body is not valid JSON";

/** The JSON of a text, or undefined for a text without any, as Jackson reads an empty body as missing. */
const jsonOrUndefinedOf = (text: string): Json | undefined => {
  const withoutMark = text.startsWith(BYTE_ORDER_MARK) ? text.slice(1) : text;
  if (withoutMark.trim() === "") {
    return undefined;
  }
  try {
    return jsonOfText(withoutMark);
  } catch {
    throw invalidProblemOf(NOT_JSON);
  }
};

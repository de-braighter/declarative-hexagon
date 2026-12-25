import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  textAt,
  writtenOf,
} from "@de-braighter/hexagon-core";
import { jsonOfText } from "@de-braighter/hexagon-flow";
import { followJackson } from "./json-structure.ts";
import { ErrorCode, Refused } from "./refused.ts";

/** The mark of the byte order that may open a text of UTF-8, which Jackson skips. */
const BYTE_ORDER_MARK = "\uFEFF";
const STRICT_UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });
/** What Jackson skips between the tokens of JSON. */
const ONLY_WHITE_SPACE = /^[ \t\n\r]*$/;
const NO_JSON = "The body is not valid JSON";
const NO_REQUEST = "The body must be one request or notification of JSON-RPC 2.0";

/** The request or notification of JSON-RPC that a body holds, as Java's door reads it, or a Refused. */
export const messageOf = (body: Uint8Array): JsonObject => {
  const value = valueOfBody(body);
  if (!isObject(value) || !isRequest(value)) {
    throw new Refused(400, ErrorCode.noRequest, NO_REQUEST);
  }
  return value;
};

/** The JSON of a body, or undefined for one without any, as Jackson reads such a body as missing. */
const valueOfBody = (body: Uint8Array): Json | undefined => {
  try {
    const decoded = STRICT_UTF8.decode(body);
    const text = decoded.startsWith(BYTE_ORDER_MARK) ? decoded.slice(1) : decoded;
    if (ONLY_WHITE_SPACE.test(text)) {
      return undefined;
    }
    const value = jsonOfText(text);
    followJackson(text, value);
    return value;
  } catch {
    throw new Refused(400, ErrorCode.noJson, NO_JSON);
  }
};

const isRequest = (message: JsonObject): boolean => {
  const id = memberOf(message, "id");
  const parameters = memberOf(message, "params");
  return (
    textAt(message, "jsonrpc") === "2.0" &&
    typeof memberOf(message, "method") === "string" &&
    (id === undefined || typeof id === "string" || isIntegral(message, id)) &&
    (parameters === undefined || isObject(parameters))
  );
};

/** Whether the id is a whole number as Jackson reads one: written without a point or an exponent. */
const isIntegral = (message: JsonObject, id: Json): boolean =>
  typeof id === "number" && !writtenOf(message).decimalTexts.has("id");

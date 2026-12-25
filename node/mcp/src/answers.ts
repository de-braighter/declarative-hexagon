import { type Json, type JsonObject, objectOfMembers } from "@de-braighter/hexagon-core";
import { textOfJson } from "@de-braighter/hexagon-flow";
import { type Answer, ContentType, Header } from "@de-braighter/hexagon-rest";
import type { Refused } from "./refused.ts";

/** The header that says when a person may call again, after too many calls. */
const RETRY_AFTER = "Retry-After";

/** An answer of JSON, which nobody keeps: the next one who asks may be somebody else. */
export const jsonAnswerOf = (
  status: number,
  headers: Readonly<Record<string, string>>,
  body: Json,
): Answer => ({
  status,
  contentType: ContentType.json,
  headers: { ...headers, [Header.cacheControl]: "no-store" },
  body: textOfJson(body),
});

/** The reply of JSON-RPC with its id, where the request has one, and a result or an error. */
export const replyOf = (message: JsonObject | undefined, member: string, value: Json): JsonObject => {
  const id = message?.id;
  return objectOfMembers(
    [["jsonrpc", "2.0"], ...(id === undefined ? [] : [["id", id] as const]), [member, value]],
    message,
  );
};

/** The answer of an error of the protocol, with the time to wait where there were too many calls. */
export const refusedAnswerOf = (refused: Refused, message: JsonObject | undefined): Answer => {
  const error = objectOfMembers([
    ["code", refused.code],
    ["message", refused.message],
    ...(refused.data === undefined ? [] : [["data", objectOfMembers(Object.entries(refused.data))] as const]),
  ]);
  const retryAfter = refused.data?.retryAfter;
  const headers: Record<string, string> =
    retryAfter === undefined ? {} : { [RETRY_AFTER]: String(retryAfter) };
  return jsonAnswerOf(refused.status, headers, replyOf(message, "error", error));
};

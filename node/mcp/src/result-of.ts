import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  objectOfMembers,
  stringOfJson,
  textAt,
} from "@de-braighter/hexagon-core";
import { HttpStatus, type Person, Problem } from "@de-braighter/hexagon-flow";
import type { Calls, DoorOutcome } from "@de-braighter/hexagon-rest";
import type { Kept } from "./door.ts";
import { ErrorCode, Refused } from "./refused.ts";
import { discoverOf, initializeOf, keptOf, McpMethod, modernOf } from "./results.ts";
import { isOffered, outcomeOfTool } from "./tool-call.ts";
import { MODERN } from "./versions.ts";

type Members = readonly (readonly [string, Json])[];

/** What a request asks for, in the version it speaks, as Java's door answers it. */
export const resultOf = async (
  message: JsonObject,
  version: string,
  calls: Calls,
  person: Person | undefined,
  kept: Kept,
): Promise<JsonObject> => {
  const isModern = version === MODERN;
  const parameters = memberOf(message, "params");
  const members = await membersOf(textAt(message, "method"), isModern, parameters, { calls, person, kept });
  if (members === undefined) {
    throw new Refused(
      isModern ? HttpStatus.notFound : HttpStatus.ok,
      ErrorCode.noMethod,
      "There is no such method",
    );
  }
  return isModern ? modernOf(members) : objectOfMembers(members);
};

/** Who asks, and with what. */
interface Asking {
  readonly calls: Calls;
  readonly person: Person | undefined;
  readonly kept: Kept;
}

const membersOf = (
  method: string,
  isModern: boolean,
  parameters: Json | undefined,
  asking: Asking,
): Promise<Members | undefined> | Members | undefined => {
  switch (method) {
    case McpMethod.toolsList:
      return listOf(parameters, isModern, asking);
    case McpMethod.toolsCall:
      return callOf(parameters, asking);
    case McpMethod.discover:
      return isModern ? discoverOf() : undefined;
    case McpMethod.initialize:
      return isModern ? undefined : initializeOf(textAt(parameters, "protocolVersion"));
    case McpMethod.ping:
      return isModern ? undefined : [];
    default:
      return undefined;
  }
};

/** Only what this person may do, so that nobody is led to try what would be refused. */
const listOf = (parameters: Json | undefined, isModern: boolean, asking: Asking): Members => {
  const cursor = memberOf(parameters, "cursor");
  if (cursor !== undefined && cursor !== null) {
    throw new Refused(HttpStatus.ok, ErrorCode.wrongParameters, "The list of tools has one page");
  }
  const shown = [...asking.kept.toolsOf(asking.calls).values()]
    .filter((tool) => isOffered(tool, asking.person))
    .map((tool) => tool.shown);
  return [["tools", shown], ...(isModern ? keptOf() : [])];
};

const callOf = async (parameters: Json | undefined, asking: Asking): Promise<Members> => {
  const wait = asking.kept.waitOf(asking.person?.id ?? "");
  if (wait > 0) {
    throw new Refused(
      HttpStatus.tooManyRequests,
      ErrorCode.noRequest,
      `Too many calls. Wait for ${wait} seconds`,
      { retryAfter: wait },
    );
  }
  const name = textAt(parameters, "name");
  const tool = asking.kept.toolsOf(asking.calls).get(name);
  if (tool === undefined) {
    throw new Refused(HttpStatus.ok, ErrorCode.wrongParameters, `Unknown tool: ${name}`);
  }
  const given = memberOf(parameters, "arguments");
  if (given !== undefined && !isObject(given)) {
    throw new Refused(HttpStatus.ok, ErrorCode.wrongParameters, "The arguments must be an object");
  }
  try {
    return saidOf(false, answeredOf(await outcomeOfTool(tool, asking.calls, given ?? {}, asking.person)));
  } catch (error) {
    if (error instanceof Problem) {
      return saidOf(true, problemOf(error));
    }
    // The details are for the operator, not for the caller.
    console.error(error);
    return saidOf(
      true,
      objectOfMembers([
        ["status", HttpStatus.internalServerError],
        ["detail", "Internal error"],
      ]),
    );
  }
};

const answeredOf = (outcome: DoorOutcome): JsonObject => {
  if (outcome.items !== undefined) {
    return objectOfMembers([
      ["items", outcome.items],
      ...(outcome.total === undefined ? [] : [["total", outcome.total] as const]),
    ]);
  }
  if (outcome.item === undefined) {
    return objectOfMembers([["done", true]]);
  }
  return objectOfMembers([
    ["item", outcome.item],
    ...(outcome.version === undefined ? [] : [["version", outcome.version] as const]),
  ]);
};

const errorOf = (error: Problem["errors"][number]): JsonObject =>
  objectOfMembers([
    ["property", error.property],
    ["message", error.message],
    ...(error.at === undefined ? [] : [["at", error.at] as const]),
  ]);

const problemOf = (problem: Problem): JsonObject => {
  const errors = problem.errors.map(errorOf);
  return objectOfMembers([
    ["status", problem.status],
    ["detail", problem.message],
    ...(errors.length === 0 ? [] : [["errors", errors] as const]),
  ]);
};

/** Twice the same, because a client passes on one or the other. */
const saidOf = (isRefused: boolean, body: JsonObject): Members => [
  [
    "content",
    [
      objectOfMembers([
        ["type", "text"],
        ["text", stringOfJson(body)],
      ]),
    ],
  ],
  ["structuredContent", body],
  ["isError", isRefused],
];

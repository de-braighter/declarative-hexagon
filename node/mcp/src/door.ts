import { type JsonObject, memberOf, objectOfMembers } from "@de-braighter/hexagon-core";
import { HttpStatus, type Person, Problem } from "@de-braighter/hexagon-flow";
import { type Answer, type Calls, type Door, Header, type Request } from "@de-braighter/hexagon-rest";
import { jsonAnswerOf, refusedAnswerOf, replyOf } from "./answers.ts";
import { limitOf } from "./limit.ts";
import { messageOf } from "./message.ts";
import { Refused } from "./refused.ts";
import { resultOf } from "./result-of.ts";
import { type Tool, toolsOf } from "./tool.ts";
import { versionOf } from "./versions.ts";

/** Where the door stands. */
export const MCP_PATH = "/mcp";
/** Where a client finds out which provider gives it a token for this address, by RFC 9728. */
const RESOURCE = `/.well-known/oauth-protected-resource${MCP_PATH}`;
const CALLS_IN_A_MINUTE = 600;
const POST = "POST";
const GET = "GET";

/**
 * Lets an agent use the application, by the Model Context Protocol over HTTP, as Java's McpDoor. The version of
 * 2026-07-28 says everything in each request. The versions before it open with a request of their own; they are
 * served too, and nothing is remembered between two requests of theirs either.
 * @param clock in nanoseconds, from any beginning
 */
export const mcpDoorOf = (clock: () => bigint = process.hrtime.bigint): Door => {
  const waitOf = limitOf(CALLS_IN_A_MINUTE, clock);
  // Made at the first request, as in Java, because only then the whole application is there.
  let tools: ReadonlyMap<string, Tool> | undefined;
  const toolsOfCalls = (calls: Calls): ReadonlyMap<string, Tool> => {
    tools ??= toolsOf(calls.offers);
    return tools;
  };
  return {
    paths: new Set([MCP_PATH, RESOURCE]),
    answerOf: (request, calls) => answerOf(request, calls, { waitOf, toolsOf: toolsOfCalls }),
  };
};

/** What the door keeps between requests: how long each person waits, and the tools. */
export interface Kept {
  readonly waitOf: (person: string) => number;
  readonly toolsOf: (calls: Calls) => ReadonlyMap<string, Tool>;
}

const answerOf = async (request: Request, calls: Calls, kept: Kept): Promise<Answer> => {
  if (request.path === RESOURCE) {
    return resourceAnswerOf(request.method, calls);
  }
  if (request.method !== POST) {
    return { status: HttpStatus.methodNotAllowed, headers: { [Header.allow]: POST } };
  }
  const personOrAnswer = await personOrAnswerOf(request, calls);
  if (personOrAnswer instanceof Unsigned) {
    return personOrAnswer.answer;
  }
  let message: JsonObject | undefined;
  try {
    message = messageOf(request.body);
    const version = versionOf(request.headers, message);
    if (memberOf(message, "id") === undefined) {
      // Nobody waits for an answer.
      return { status: HttpStatus.accepted, headers: {} };
    }
    const result = await resultOf(message, version, calls, personOrAnswer.person, kept);
    return jsonAnswerOf(HttpStatus.ok, {}, replyOf(message, "result", result));
  } catch (error) {
    if (error instanceof Refused) {
      return refusedAnswerOf(error, message);
    }
    throw error;
  }
};

/** The answer of a request that names a person wrongly, or names none where a provider gives tokens. */
class Unsigned {
  readonly answer: Answer;
  constructor(answer: Answer) {
    this.answer = answer;
  }
}

const personOrAnswerOf = async (
  request: Request,
  calls: Calls,
): Promise<{ readonly person: Person | undefined } | Unsigned> => {
  try {
    return { person: await calls.personOf(request) };
  } catch (error) {
    if (!(error instanceof Problem) || error.status !== HttpStatus.unauthorized) {
      throw error;
    }
    const isGiven = request.headers.has("authorization");
    const pointer = `${isGiven ? 'error="invalid_token", ' : ""}resource_metadata="${calls.address ?? "null"}${RESOURCE}"`;
    const challenge = calls.issuer === undefined ? "Bearer" : `Bearer ${pointer}`;
    const body = objectOfMembers([
      ["status", HttpStatus.unauthorized],
      ["detail", error.message],
    ]);
    return new Unsigned(jsonAnswerOf(HttpStatus.unauthorized, { [Header.authenticate]: challenge }, body));
  }
};

const resourceAnswerOf = (method: string, calls: Calls): Answer => {
  if (calls.issuer === undefined) {
    throw new Problem(HttpStatus.notFound, "Not found");
  }
  if (method !== GET) {
    return { status: HttpStatus.methodNotAllowed, headers: { [Header.allow]: GET } };
  }
  const resource = objectOfMembers([
    ["resource", `${calls.address ?? "null"}${MCP_PATH}`],
    ["authorization_servers", [calls.issuer]],
    ["bearer_methods_supported", ["header"]],
  ]);
  return jsonAnswerOf(HttpStatus.ok, {}, resource);
};

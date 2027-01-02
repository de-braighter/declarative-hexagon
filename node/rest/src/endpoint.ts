import { isObject, type Operation, Operations, textOfJson } from "@de-braighter/hexagon-core";
import {
  type CallInput,
  type Gate,
  HttpStatus,
  isOpen,
  type Offer,
  type Outcome,
  Problem,
  tagsOf,
  tagTextOf,
} from "@de-braighter/hexagon-flow";
import { acceptedFormOf } from "./accepted.ts";
import { checkBody, DEFAULT_MAX_REQUEST_BYTES, objectOfBody } from "./body.ts";
import type { Calls, Door } from "./door.ts";
import { answerThroughDoor, doorsByPathOf } from "./door-answer.ts";
import { callsOf } from "./door-calls.ts";
import { checkOrigin } from "./origin.ts";
import { fileAnswerOf, type ServedFile } from "./pages.ts";
import { answerOfProblem, problemAnswerOf } from "./problem-answer.ts";
import { queryOf } from "./query-string.ts";
import { type Answer, ContentType, Header, type Request } from "./request.ts";
import { requestBytesOf } from "./request-bytes.ts";
import type { SignIn } from "./sign-in.ts";

/** Speaks HTTP for the woven resources, whatever server receives the requests. */
export type Endpoint = (request: Request) => Promise<Answer>;

/** What every answer of one endpoint shares. */
interface Outside {
  /** The files of the pages of the whole application, by their path. */
  readonly filesByPath: ReadonlyMap<string, ServedFile>;
  /** The other ways into the whole application, by the paths they stand at, and what they can do there. */
  readonly doorsByPath: ReadonlyMap<string, Door>;
  readonly calls: Calls;
  readonly maxRequestBytes: number;
}

/** The type of a page that a sign-in answers, as Java's endpoint names it. */
const SIGN_IN_PAGE = "text/html; charset=utf-8";

/** What stands beside the gate of an application. */
export interface Beside {
  /** Who knows the person behind a request, for the parts too; absent where the application knows nobody. */
  readonly signIn?: SignIn;
  /** The files of the pages, by their path; only the whole has some. */
  readonly filesByPath?: ReadonlyMap<string, ServedFile>;
  /** The other ways into the application, such as the one of agents; only the whole has some. */
  readonly doors?: readonly Door[];
  /** How many bytes a request may hold, 1 MiB where nothing is said. */
  readonly maxRequestBytes?: number | undefined;
}

/** The endpoint of the application behind the gate. Every answer says that its type is meant. */
export const endpointOf = (gate: Gate, beside: Beside = {}): Endpoint => {
  const outside = {
    filesByPath: beside.filesByPath ?? new Map(),
    doorsByPath: doorsByPathOf(beside.doors ?? []),
    calls: callsOf(gate, beside.signIn),
    maxRequestBytes: beside.maxRequestBytes ?? DEFAULT_MAX_REQUEST_BYTES,
  };
  return async (request) => {
    const answer = await answerOf(gate, outside, request, beside.signIn);
    return { ...answer, headers: { ...answer.headers, [Header.noSniff]: "nosniff" } };
  };
};

const answerOf = async (
  gate: Gate,
  outside: Outside,
  request: Request,
  signIn: SignIn | undefined,
): Promise<Answer> => {
  try {
    const door = outside.doorsByPath.get(request.path);
    if (door !== undefined) {
      return await answerThroughDoor(door, outside.calls, request, signIn, outside.maxRequestBytes);
    }
    checkOrigin(request, signIn);
    if (signIn?.paths.has(request.path)) {
      return await signInAnswerOf(signIn, request);
    }
    const file = await fileAnswerOf(outside.filesByPath, request, { gate, signIn });
    if (file !== undefined) {
      return file;
    }
    return await dispatch(gate, request, signIn, outside.maxRequestBytes);
  } catch (error) {
    if (error instanceof Problem) {
      return answerOfProblem(error, request);
    }
    // The details are for the operator, not for the caller.
    console.error(error);
    return problemAnswerOf(HttpStatus.internalServerError, "Internal error", [], {});
  }
};

const signInAnswerOf = async (signIn: SignIn, request: Request): Promise<Answer> => {
  const answer = await signIn.answerOf(request);
  const page = answer.html === undefined ? {} : { body: answer.html };
  return { status: answer.status, contentType: SIGN_IN_PAGE, headers: answer.headers, ...page };
};

/** Turns the request into a call, sends it through the gate and answers with the result. */
const dispatch = async (
  gate: Gate,
  request: Request,
  signIn: SignIn | undefined,
  maxRequestBytes: number,
): Promise<Answer> => {
  const { offers, id } = gate.offersAt(request.path);
  const offer = offers.find((one) => one.operation.method === request.method.toLowerCase());
  if (offer === undefined) {
    const allowed = offers.map((one) => one.operation.method.toUpperCase()).join(", ");
    return problemAnswerOf(
      HttpStatus.methodNotAllowed,
      `The contract does not offer ${request.method} ${request.path}`,
      [],
      { [Header.allow]: allowed },
    );
  }
  const person = await signIn?.personOf(request);
  const outcome = await gate.call(
    offer,
    inputOfRequest(offer.operation, request, id, requestBytesOf(offer, maxRequestBytes)),
    person,
  );
  const document = await documentAnswerOf(offer, outcome, request);
  if (document !== undefined) {
    return document;
  }
  const body =
    outcome.answer === undefined ? {} : { contentType: ContentType.json, body: textOfJson(outcome.answer) };
  return { status: offer.operation.status, headers: headersOf(offer, outcome), ...body };
};

/** The item in the form that the caller prefers to JSON, or undefined where it prefers none. */
const documentAnswerOf = async (
  offer: Offer,
  outcome: Outcome,
  request: Request,
): Promise<Answer | undefined> => {
  const { answer } = outcome;
  if (!isObject(answer)) {
    return undefined;
  }
  const forms = offer.documents.filter(({ isOf }) => isOf === undefined || isOf(answer));
  const form = acceptedFormOf(request.headers.get(Header.accept), forms);
  if (form === undefined) {
    return undefined;
  }
  const written = await form.writtenOf(answer);
  // The ETag names the item as JSON, so another form of it goes without one.
  const { [Header.eTag]: _tag, ...headers } = headersOf(offer, outcome);
  return {
    status: offer.operation.status,
    contentType: written.contentType,
    headers: { ...headers, ...written.headers },
    body: written.content,
  };
};

const headersOf = (offer: Offer, outcome: Outcome): Readonly<Record<string, string>> => ({
  // The next person at this browser may be another one.
  ...(isOpen(offer) ? {} : { [Header.cacheControl]: "no-store" }),
  ...(offer.documents.length === 0 ? {} : { [Header.vary]: "Accept" }),
  ...(outcome.total === undefined ? {} : { [Header.totalCount]: String(outcome.total) }),
  ...(outcome.revision === undefined ? {} : { [Header.eTag]: tagTextOf(outcome.revision) }),
});

/** What a request over HTTP sends: its query for a list, else its body, and the header If-Match. */
const inputOfRequest = (
  operation: Operation,
  request: Request,
  id: string | undefined,
  maxRequestBytes: number,
): CallInput => ({
  ...(id === undefined || !operation.isOnItem ? {} : { id }),
  check: () => checkBody(request.body, request.headers.get(Header.contentType), maxRequestBytes),
  isGiven: request.body.length > 0,
  read: () => (operation.name === Operations.list.name ? queryOf(request.query) : objectOfBody(request.body)),
  expectedTags: () => tagsOf(request.headers.get(Header.ifMatch)),
});

import { callOf, type Operation, textOfJson } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, tagTextOf } from "@de-braighter/hexagon-flow";
import { accessOf, allow } from "./access.ts";
import { checkBody } from "./body.ts";
import type { Calls, Door } from "./door.ts";
import { answerThroughDoor, doorsByPathOf } from "./door-answer.ts";
import { callsOf } from "./door-calls.ts";
import { inputOfRequest, invoke } from "./invoke.ts";
import { checkOrigin } from "./origin.ts";
import { fileAnswerOf, type ServedFile } from "./pages.ts";
import { answerOfProblem, problemAnswerOf } from "./problem-answer.ts";
import { type Answer, ContentType, Header, type Request } from "./request.ts";
import {
  isAtOrBelow,
  operationsOfRoute,
  type Route,
  routeOf,
  type Served,
  type ServedPlace,
} from "./route.ts";
import type { SignIn } from "./sign-in.ts";

/** Speaks HTTP for the woven resources, whatever server receives the requests. */
export type Endpoint = (request: Request) => Promise<Answer>;

/** What every answer of one endpoint shares: the calls that exist inside and are not offered to the outside. */
interface Outside {
  readonly hiddenCalls: ReadonlySet<string>;
  /** The files of the pages of the whole application, by their path. */
  readonly filesByPath: ReadonlyMap<string, ServedFile>;
  /** The other ways into the whole application, by the paths they stand at, and what they can do there. */
  readonly doorsByPath: ReadonlyMap<string, Door>;
  readonly calls: Calls;
}

/** The type of a page that a sign-in answers, as Java's endpoint names it. */
const SIGN_IN_PAGE = "text/html; charset=utf-8";

/** What an application is made of beside its own resources. */
export interface Inside {
  /** The applications it is made of, by the place they stand at. */
  readonly partsByPlace?: ReadonlyMap<string, ServedPlace>;
  /** The calls, such as GET /library/members, that answer as a path nobody has. */
  readonly hiddenCalls?: ReadonlySet<string>;
  /** Who knows the person behind a request, for the parts too; absent where the application knows nobody. */
  readonly signIn?: SignIn;
  /** The files of the pages, by their path; only the whole has some. */
  readonly filesByPath?: ReadonlyMap<string, ServedFile>;
  /** The other ways into the application, such as the one of agents; only the whole has some. */
  readonly doors?: readonly Door[];
}

/** The endpoint of an application whose resources are these, by path. Every answer says that its type is meant. */
export const endpointOf = (servedByPath: ReadonlyMap<string, Served>, inside: Inside = {}): Endpoint => {
  const served = { servedByPath, partsByPlace: inside.partsByPlace ?? new Map() };
  const hiddenCalls = inside.hiddenCalls ?? new Set<string>();
  const outside = {
    hiddenCalls,
    filesByPath: inside.filesByPath ?? new Map(),
    doorsByPath: doorsByPathOf(inside.doors ?? []),
    calls: callsOf(served, hiddenCalls, inside.signIn),
  };
  return async (request) => {
    const answer = await answerOf(served, outside, request, inside.signIn);
    return { ...answer, headers: { ...answer.headers, [Header.noSniff]: "nosniff" } };
  };
};

const answerOf = async (
  served: ServedPlace,
  outside: Outside,
  request: Request,
  signIn: SignIn | undefined,
): Promise<Answer> => {
  try {
    const door = outside.doorsByPath.get(request.path);
    if (door !== undefined) {
      return await answerThroughDoor(door, outside.calls, request, signIn);
    }
    checkOrigin(request, signIn);
    if (signIn?.paths.has(request.path)) {
      return await signInAnswerOf(signIn, request);
    }
    const file = await fileAnswerOf(outside.filesByPath, request, {
      served,
      signIn,
      hiddenCalls: outside.hiddenCalls,
    });
    if (file !== undefined) {
      return file;
    }
    return await answerAt(served, "", outside, request, signIn);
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

/**
 * The answer of the part whose place the path lies in, or else of the resources of this place. The sign-in is the one
 * of the whole application, and every part hears from it who asks, as in Java.
 */
const answerAt = (
  served: ServedPlace,
  place: string,
  outside: Outside,
  request: Request,
  signIn: SignIn | undefined,
): Promise<Answer> => {
  for (const [at, part] of served.partsByPlace) {
    if (isAtOrBelow(request.path, at)) {
      const inside = request.path.length === at.length ? "/" : request.path.slice(at.length);
      return answerAt(part, place + at, outside, { ...request, path: inside }, signIn);
    }
  }
  return dispatch(served.servedByPath, place, outside, request, signIn);
};

/** Turns the request into a call, sends it through the hexagon and answers with the result. */
const dispatch = async (
  servedByPath: ReadonlyMap<string, Served>,
  place: string,
  outside: Outside,
  request: Request,
  signIn: SignIn | undefined,
): Promise<Answer> => {
  const route = routeOf(servedByPath, request.path, place);
  const available = operationsOfRoute(route);
  const offered = offeredOf(route, available, place, outside);
  if (offered.length === 0 && available.length > 0) {
    // A hidden call is not there for the outside, so it answers like a path nobody has.
    throw new Problem(HttpStatus.notFound, `No resource at ${place}${request.path}`);
  }
  const operation = offered.find((one) => one.method === request.method.toLowerCase());
  if (operation === undefined) {
    const allowed = offered.map((one) => one.method.toUpperCase()).join(", ");
    return problemAnswerOf(
      HttpStatus.methodNotAllowed,
      `The contract does not offer ${request.method} ${place}${request.path}`,
      [],
      {
        [Header.allow]: allowed,
      },
    );
  }
  // First who, then what: nobody hears anything about an item or a body that is not theirs to change.
  const person = await signIn?.personOf(request);
  allow(accessOf(route, operation), person);
  checkBody(request.body, request.headers.get(Header.contentType));
  const outcome = await invoke(route, operation, inputOfRequest(operation, request), person);
  const headers: Record<string, string> = {};
  if (!accessOf(route, operation).isOpen) {
    // The next person at this browser may be another one.
    headers[Header.cacheControl] = "no-store";
  }
  if (outcome.total !== undefined) {
    headers[Header.totalCount] = String(outcome.total);
  }
  if (outcome.revision !== undefined) {
    headers[Header.eTag] = tagTextOf(outcome.revision);
  }
  const body =
    outcome.answer === undefined ? {} : { contentType: ContentType.json, body: textOfJson(outcome.answer) };
  return { status: operation.status, headers, ...body };
};

/** The operations of the route that the outside may call. */
const offeredOf = (
  route: Route,
  available: readonly Operation[],
  place: string,
  outside: Outside,
): readonly Operation[] => {
  const path = place + route.served.resource.path;
  return available.filter((operation) => !outside.hiddenCalls.has(callOf(path, operation)));
};

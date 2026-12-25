import { type Access, callOf, EVERYBODY, type Operation } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, tagTextOf, textOfJson } from "@de-braighter/hexagon-flow";
import { checkBody } from "./body.ts";
import { invoke } from "./invoke.ts";
import { checkOrigin } from "./origin.ts";
import { answerOfProblem, problemAnswerOf } from "./problem-answer.ts";
import { type Answer, ContentType, Header, type Request } from "./request.ts";
import { operationsOfRoute, type Route, routeOf, type Served, type ServedPlace } from "./route.ts";

/** Speaks HTTP for the woven resources, whatever server receives the requests. */
export type Endpoint = (request: Request) => Promise<Answer>;

/** What every answer of one endpoint shares: the calls that exist inside and are not offered to the outside. */
interface Outside {
  readonly hiddenCalls: ReadonlySet<string>;
}

/** What an application is made of beside its own resources. */
export interface Inside {
  /** The applications it is made of, by the place they stand at. */
  readonly partsByPlace?: ReadonlyMap<string, ServedPlace>;
  /** The calls, such as GET /library/members, that answer as a path nobody has. */
  readonly hiddenCalls?: ReadonlySet<string>;
}

/** The endpoint of an application whose resources are these, by path. Every answer says that its type is meant. */
export const endpointOf =
  (servedByPath: ReadonlyMap<string, Served>, inside: Inside = {}): Endpoint =>
  async (request) => {
    const served = { servedByPath, partsByPlace: inside.partsByPlace ?? new Map() };
    const answer = await answerOf(served, { hiddenCalls: inside.hiddenCalls ?? new Set() }, request);
    return { ...answer, headers: { ...answer.headers, [Header.noSniff]: "nosniff" } };
  };

const answerOf = async (served: ServedPlace, outside: Outside, request: Request): Promise<Answer> => {
  try {
    checkOrigin(request, false);
    return await answerAt(served, "", outside, request);
  } catch (error) {
    if (error instanceof Problem) {
      return answerOfProblem(error);
    }
    // The details are for the operator, not for the caller.
    console.error(error);
    return problemAnswerOf(HttpStatus.internalServerError, "Internal error", [], {});
  }
};

/** The answer of the part whose place the path lies in, or else of the resources of this place. */
const answerAt = (
  served: ServedPlace,
  place: string,
  outside: Outside,
  request: Request,
): Promise<Answer> => {
  for (const [at, part] of served.partsByPlace) {
    if (request.path === at || request.path.startsWith(`${at}/`)) {
      const inside = request.path.length === at.length ? "/" : request.path.slice(at.length);
      return answerAt(part, place + at, outside, { ...request, path: inside });
    }
  }
  return dispatch(served.servedByPath, place, outside, request);
};

/** Turns the request into a call, sends it through the hexagon and answers with the result. */
const dispatch = async (
  servedByPath: ReadonlyMap<string, Served>,
  place: string,
  outside: Outside,
  request: Request,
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
  allow(accessOf(route, operation));
  checkBody(request.body, request.headers.get(Header.contentType));
  const outcome = await invoke(route, operation, request);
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

const accessOf = (route: Route, operation: Operation): Access =>
  route.served.resource.accesses.get(operation.name) ?? EVERYBODY;

/** Nobody is signed in, since this build has no sign-in yet, so only what everybody may do is allowed. */
const allow = (access: Access): void => {
  if (!access.isOpen) {
    throw new Problem(HttpStatus.unauthorized, "Sign in first");
  }
};

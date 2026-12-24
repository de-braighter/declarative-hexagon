import type { Access, Operation } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, tagTextOf, textOfJson } from "@de-braighter/hexagon-flow";
import { checkBody } from "./body.ts";
import { invoke } from "./invoke.ts";
import { checkOrigin } from "./origin.ts";
import { answerOfProblem, problemAnswerOf } from "./problem-answer.ts";
import { type Answer, ContentType, Header, type Request } from "./request.ts";
import { offeredOf, type Route, routeOf, type Served } from "./route.ts";

/** Speaks HTTP for the woven resources, whatever server receives the requests. */
export type Endpoint = (request: Request) => Promise<Answer>;

/** The endpoint of an application whose resources are these, by path. Every answer says that its type is meant. */
export const endpointOf =
  (servedByPath: ReadonlyMap<string, Served>): Endpoint =>
  async (request) => {
    const answer = await answerOf(servedByPath, request);
    return { ...answer, headers: { ...answer.headers, [Header.noSniff]: "nosniff" } };
  };

const answerOf = async (servedByPath: ReadonlyMap<string, Served>, request: Request): Promise<Answer> => {
  try {
    checkOrigin(request, false);
    return await dispatch(servedByPath, request);
  } catch (error) {
    if (error instanceof Problem) {
      return answerOfProblem(error);
    }
    // The details are for the operator, not for the caller.
    console.error(error);
    return problemAnswerOf(HttpStatus.internalServerError, "Internal error", [], {});
  }
};

/** Turns the request into a call, sends it through the hexagon and answers with the result. */
const dispatch = async (servedByPath: ReadonlyMap<string, Served>, request: Request): Promise<Answer> => {
  const route = routeOf(servedByPath, request.path, "");
  const offered = offeredOf(route);
  const operation = offered.find((one) => one.method === request.method.toLowerCase());
  if (operation === undefined) {
    const allowed = offered.map((one) => one.method.toUpperCase()).join(", ");
    return problemAnswerOf(
      HttpStatus.methodNotAllowed,
      `The contract does not offer ${request.method} ${request.path}`,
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

const EVERYBODY: Access = { isOpen: true, alternatives: [] };

const accessOf = (route: Route, operation: Operation): Access =>
  route.served.resource.accesses.get(operation.name) ?? EVERYBODY;

/** Nobody is signed in, since this build has no sign-in yet, so only what everybody may do is allowed. */
const allow = (access: Access): void => {
  if (!access.isOpen) {
    throw new Problem(HttpStatus.unauthorized, "Sign in first");
  }
};

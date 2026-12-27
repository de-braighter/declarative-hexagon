import { textOfJson } from "@de-braighter/hexagon-core";
import { HttpStatus, type Problem, type PropertyError } from "@de-braighter/hexagon-flow";
import { type Answer, ContentType, Header, type Request } from "./request.ts";
import { bringsToken } from "./sign-in-request.ts";

/** A problem as application/problem+json: the status, a detail for a person, and the errors of single properties. */
export const answerOfProblem = (problem: Problem, request: Request): Answer => {
  const challenge = bringsToken(request) ? "Bearer" : "Session";
  const headers: Record<string, string> =
    problem.status === HttpStatus.unauthorized ? { [Header.authenticate]: challenge } : {};
  return problemAnswerOf(problem.status, problem.message, problem.errors, headers);
};

export const problemAnswerOf = (
  status: number,
  detail: string,
  errors: readonly PropertyError[],
  headers: Readonly<Record<string, string>>,
): Answer => {
  const body = errors.length === 0 ? { status, detail } : { status, detail, errors: errors.map(errorOf) };
  return { status, contentType: ContentType.problem, headers, body: textOfJson(body) };
};

const errorOf = ({ property, message, at }: PropertyError): Record<string, string> =>
  at === undefined ? { property, message } : { property, message, at };

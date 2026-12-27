import { checkBody } from "./body.ts";
import type { Calls, Door } from "./door.ts";
import { checkProgram } from "./origin.ts";
import { type Answer, Header, type Request } from "./request.ts";
import type { SignIn } from "./sign-in.ts";

/** The doors by each path they stand at. */
export const doorsByPathOf = (doors: readonly Door[]): ReadonlyMap<string, Door> =>
  new Map(doors.flatMap((door) => [...door.paths].map((path) => [path, door] as const)));

/** The answer of a door, once the request comes from a program or a page of this application, with a body it takes. */
export const answerThroughDoor = (
  door: Door,
  calls: Calls,
  request: Request,
  signIn: SignIn | undefined,
  maxRequestBytes: number,
): Promise<Answer> => {
  checkProgram(request, signIn);
  checkBody(request.body, request.headers.get(Header.contentType), maxRequestBytes);
  return door.answerOf(request, calls);
};

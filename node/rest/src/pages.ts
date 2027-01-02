import {
  isTogether,
  type JsonObject,
  type Operation,
  segmentOf,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { type Gate, HttpStatus, lastOf } from "@de-braighter/hexagon-flow";
import { problemAnswerOf } from "./problem-answer.ts";
import { type Answer, ContentType, Header, type Request, RequestMethod } from "./request.ts";
import { type SignIn, SignInPath } from "./sign-in.ts";

/** One file of a page as it is sent. */
export interface PageFile {
  readonly contentType: string;
  readonly content: Uint8Array;
}

/** Stands for the file that says who has the page open, which only the request can answer, as Java's Pages.PERSON. */
export const WHO_ASKS = { whoAsks: true } as const;

/** A file that the application serves at its path: one of a page, or the answer about who asks. */
export type ServedFile = PageFile | typeof WHO_ASKS;

/** The page may load and reach nothing but its own application, and no other page may frame it. */
const FILE_HEADERS: Readonly<Record<string, string>> = {
  [Header.contentSecurityPolicy]:
    "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; " +
    "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
  [Header.cacheControl]: "no-cache",
};

/** What the endpoint knows to answer about who asks. */
export interface Asked {
  readonly gate: Gate;
  readonly signIn: SignIn | undefined;
}

/** The answer of the file at the path of the request, or none where no file is there, as Java's endpoint answers it. */
export const fileAnswerOf = async (
  filesByPath: ReadonlyMap<string, ServedFile>,
  request: Request,
  asked: Asked,
): Promise<Answer | undefined> => {
  const file = filesByPath.get(request.path);
  const isStart = file === undefined && filesByPath.has(`${request.path}/`);
  if (file === undefined && !isStart) {
    return undefined;
  }
  if (request.method !== RequestMethod.get && request.method !== RequestMethod.head) {
    return problemAnswerOf(HttpStatus.methodNotAllowed, "This is a page", [], {
      [Header.allow]: "GET, HEAD",
    });
  }
  if (file === undefined) {
    // Relative, because the application may not know the address it is reached at.
    return {
      status: HttpStatus.permanentRedirect,
      headers: { [Header.location]: `${lastOf(request.path)}/` },
    };
  }
  if ("whoAsks" in file) {
    return whoAsksOf(request, asked);
  }
  return { status: HttpStatus.ok, contentType: file.contentType, headers: FILE_HEADERS, body: file.content };
};

/** Who asks, and what this person may do, in the order of the paths. A page offers only that. */
const whoAsksOf = async (request: Request, asked: Asked): Promise<Answer> => {
  const person = await asked.signIn?.personOf(request);
  const unseenByPath = asked.gate.unseenByPath(person);
  const mayByPath = [...asked.gate.allowedByPath(person)].map(
    ([path, allowed]) => [path, mayOf(allowed, unseenByPath.get(path))] as const,
  );
  const answer = {
    name: person?.name ?? null,
    signIn: asked.signIn?.paths.has(SignInPath.in) ?? false,
    may: Object.fromEntries(mayByPath),
  };
  return {
    status: HttpStatus.ok,
    contentType: ContentType.json,
    headers: { [Header.cacheControl]: "no-store" },
    body: textOfJson(answer),
  };
};

/** What the person may call at a path, each by its segment, also the actions with several items, and what stays unseen there. */
const mayOf = (allowed: readonly Operation[], unseen: readonly string[] | undefined): JsonObject => {
  const together = allowed.filter(isTogether).map(segmentOf);
  return {
    operations: allowed.filter((operation) => !operation.isAction).map(segmentOf),
    actions: allowed.filter((operation) => operation.isAction && operation.isOnItem).map(segmentOf),
    ...(together.length === 0 ? {} : { together }),
    ...(unseen === undefined ? {} : { unseen: [...unseen] }),
  };
};

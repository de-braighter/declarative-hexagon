import { callOf, EVERYBODY, type Operation, segmentOf } from "@de-braighter/hexagon-core";
import { HttpStatus, type Person, textOfJson } from "@de-braighter/hexagon-flow";
import { isAllowed } from "./access.ts";
import { problemAnswerOf } from "./problem-answer.ts";
import { type Answer, ContentType, Header, type Request, RequestMethod } from "./request.ts";
import { lastOf, type Served, type ServedPlace } from "./route.ts";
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
  readonly served: ServedPlace;
  readonly signIn: SignIn | undefined;
  /** The calls that the application hides, which the page does not offer either. */
  readonly hiddenCalls: ReadonlySet<string>;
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
  const mayByPath = resourcesOf(asked.served, "")
    .sort(([one], [other]) => (one < other ? -1 : 1))
    .map(([path, served]) => [path, mayOf(path, served, person, asked.hiddenCalls)] as const);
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

/** The resources here and in the parts, by the path under which the outside reaches each. */
const resourcesOf = (served: ServedPlace, place: string): [string, Served][] => [
  ...[...served.servedByPath].map(([path, one]): [string, Served] => [place + path, one]),
  ...[...served.partsByPlace].flatMap(([at, part]) => resourcesOf(part, place + at)),
];

/** The operations and the actions of a resource that the person may call and the outside finds, each by its segment. */
const mayOf = (
  path: string,
  served: Served,
  person: Person | undefined,
  hiddenCalls: ReadonlySet<string>,
): { operations: string[]; actions: string[] } => {
  const isOffered = (operation: Operation): boolean =>
    !hiddenCalls.has(callOf(path, operation)) &&
    isAllowed(served.resource.accesses.get(operation.name) ?? EVERYBODY, person);
  const allowed = [...served.resource.operations.values()].filter(isOffered);
  return {
    operations: allowed.filter((operation) => !operation.isAction).map(segmentOf),
    actions: allowed.filter((operation) => operation.isAction).map(segmentOf),
  };
};

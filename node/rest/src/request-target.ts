import { HttpStatus } from "@de-braighter/hexagon-flow";

/** Where a request goes: its path and its query, both as sent, before any decoding. */
export interface Target {
  readonly path: string;
  readonly query?: string;
}

/** What the JDK's HTTP server answers before the application sees a request, as a status and a text of HTML. */
export interface Refusal {
  readonly status: number;
  readonly words: string;
}

/**
 * The signs that java.net.URI takes, from RFC 2396 and 2732: in a path the letters, digits and marks, an escape of
 * two hex digits, a few reserved signs and any sign beyond ASCII; in a query and a fragment the brackets and the
 * question mark too. The JDK's server refuses any other target.
 */
const PATH_SIGNS = /^(?:[A-Za-z0-9\-_.!~*'();/:@&=+$,]|%[0-9A-Fa-f]{2}|[\u0080-\u{10FFFF}])*$/u;
const QUERY_SIGNS = /^(?:[A-Za-z0-9\-_.!~*'();/?:@&=+$,[\]]|%[0-9A-Fa-f]{2}|[\u0080-\u{10FFFF}])*$/u;

/** A target in absolute form, such as http://localhost/notes, which names its host before the path. */
const ABSOLUTE = /^[A-Za-z][A-Za-z0-9+.-]*:\/\/[^/?]*/;

/** What follows this sign is the fragment, which java.net.URI takes and the server does not pass on. */
const FRAGMENT = "#";
const QUERY = "?";

const BAD_URI: Refusal = { status: HttpStatus.badRequest, words: "Bad request URI" };
const NO_CONTEXT: Refusal = { status: HttpStatus.notFound, words: "No context found for request" };

/** The target of a request as the JDK's server reads it, or what that server answers instead. */
export const targetOf = (sent: string): Target | Refusal => {
  const [reference = "", fragment = "", ...beyond] = sent.split(FRAGMENT);
  const target = reference.replace(ABSOLUTE, "");
  const mark = target.indexOf(QUERY);
  const path = mark < 0 ? target : target.slice(0, mark);
  const query = mark < 0 ? undefined : target.slice(mark + 1);
  const isWellFormed =
    PATH_SIGNS.test(path) &&
    QUERY_SIGNS.test(query ?? "") &&
    QUERY_SIGNS.test(fragment) &&
    beyond.length === 0;
  if (!isWellFormed || sent.startsWith("//")) {
    return BAD_URI;
  }
  if (!path.startsWith("/")) {
    return NO_CONTEXT;
  }
  return query === undefined ? { path } : { path, query };
};

/** The page of HTML that the JDK's server answers a refusal with. */
export const pageOf = (refusal: Refusal): string =>
  `<h1>${refusal.status} ${REASONS.get(refusal.status) ?? ""}</h1>${refusal.words}`;

const REASONS = new Map<number, string>([
  [HttpStatus.badRequest, "Bad Request"],
  [HttpStatus.notFound, "Not Found"],
]);

export const isRefusal = (target: Target | Refusal): target is Refusal => "status" in target;

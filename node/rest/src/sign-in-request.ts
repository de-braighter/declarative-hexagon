import { invalidProblemOf } from "@de-braighter/hexagon-flow";
import { Header, type Request } from "./request.ts";
import { textOfEscapes } from "./url-decoding.ts";

/** The scheme of a token in the header Authorization, with the space after it, compared without case. */
const BEARER = "bearer ";

/** Whether a program brings a token in the header Authorization, as Java's SignIn.Request. It counts before any cookie. */
export const bringsToken = (request: Request): boolean =>
  request.headers.get(Header.authorization)?.slice(0, BEARER.length).toLowerCase() === BEARER;

/** Printable ASCII, no second slash and no backslash, since browsers take those for a host; as Java's SignIn. */
const PATH_OF_THIS_APPLICATION = /^\/([!-.0-[\]-~][!-[\]-~]{0,1000})?$/;

/** What Java's String.strip takes off both ends: the white space of Character.isWhitespace, never a no-break space. */
const JAVA_WHITE_SPACE =
  // biome-ignore lint/suspicious/noControlCharactersInRegex: Java's strip takes the separators U+001C to U+001F.
  /^[\t\n\v\f\r\u001C-\u001F \u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]+|[\t\n\v\f\r\u001C-\u001F \u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]+$/g;

/** Where a page goes after a sign-in when the request names no way back of this application. */
export const START_PAGE = "/ui/";

/** The cookie with this name as it was sent, or undefined, read as Java's SignIn.Request reads it. */
export const cookieOf = (request: Request, name: string): string | undefined => {
  for (const pair of (request.headers.get(Header.cookie) ?? "").split(";")) {
    const [first, ...rest] = pair.replace(JAVA_WHITE_SPACE, "").split("=");
    if (first === name && rest.length > 0) {
      return rest.join("=");
    }
  }
  return undefined;
};

/** The parameter with this name out of the query, decoded, or undefined. Its name is compared as it was sent. */
export const parameterOf = (request: Request, name: string): string | undefined => {
  for (const pair of javaSplitOf(request.query ?? "", "&")) {
    const [first, ...rest] = pair.split("=");
    if (first === name && rest.length > 0) {
      return decodedOf(rest.join("="));
    }
  }
  return undefined;
};

/** The way back after the sign-in: only a path of this application, so that a link cannot lead elsewhere. */
export const backOf = (request: Request): string => {
  const back = request.query === undefined ? undefined : parameterOf(request, "back");
  return back !== undefined && PATH_OF_THIS_APPLICATION.test(back) ? back : START_PAGE;
};

/** Text out of a URL, as Java's URLDecoder reads it; a broken escape is the caller's mistake. */
export const decodedOf = (text: string): string => {
  try {
    return textOfEscapes(text, true);
  } catch {
    throw invalidProblemOf("The request is not encoded as a URL");
  }
};

/** Java's String.split: the parts between the separators, without the empty ones at the end. */
const javaSplitOf = (text: string, separator: string): readonly string[] => {
  const parts = text.split(separator);
  while (parts.length > 1 && parts.at(-1) === "") {
    parts.pop();
  }
  return parts;
};

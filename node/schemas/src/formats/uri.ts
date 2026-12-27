import { wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";
import { type ParsedUri, parsedUriOf } from "./uri-parser.ts";

/**
 * What networknt's `AbstractRFC3986Format` takes from a text that `java.net.URI` refuses: a scheme followed by
 * `//`, or `//` alone, or a scheme and a colon, each as the whole text. The class `+-\.` in Java holds `+ , - .`.
 */
const VALID_WHEN_REFUSED = wholeOf("([A-Za-z0-9+,\\-.]*:)?//|[A-Za-z0-9+,\\-.]+:");
const LAST_PLAIN = 0x7f;

/** Whether a URI holds only signs below DEL, which RFC 3986 asks and `java.net.URI` does not. */
const isPlain = (text: string): boolean =>
  Array.from(text).every((sign) => (sign.codePointAt(0) ?? 0) < LAST_PLAIN);

/** Whether a read URI is one that networknt's `UriReferenceFormat` accepts: plain, and no bracket in its query. */
const isReference = (text: string, uri: ParsedUri): boolean =>
  isPlain(text) && !(uri.query?.includes("[") ?? false) && !(uri.query?.includes("]") ?? false);

/** Whether a text is a URI reference, as networknt 1.5.9 judges it through `java.net.URI`. */
export const isUriReference: FormatTest = (text) => {
  const uri = parsedUriOf(text);
  return uri === undefined ? VALID_WHEN_REFUSED.test(text) : isReference(text, uri);
};

/** Whether a text is a URI, as networknt 1.5.9 judges it: a URI reference that names a scheme. */
export const isUri: FormatTest = (text) => {
  const uri = parsedUriOf(text);
  return uri === undefined ? VALID_WHEN_REFUSED.test(text) : uri.isAbsolute && isReference(text, uri);
};

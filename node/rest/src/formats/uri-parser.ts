import { UriClass } from "./uri-classes.ts";
import { parseServer } from "./uri-server.ts";
import { UriSyntaxError, UriText } from "./uri-text.ts";

/** What a format asks of a URI that `java.net.URI` reads: whether it names a scheme, its raw query and fragment. */
export interface ParsedUri {
  readonly isAbsolute: boolean;
  readonly query: string | undefined;
  readonly fragment: string | undefined;
}

/**
 * The place after an authority, as `URI.parseAuthority` reads it with no server authority required: a server
 * where its signs make one, else a registry name, else the refusal that the server's read gave.
 */
const parseAuthority = (text: UriText, start: number, end: number): number => {
  const isBracketed = text.scanUntil(start, end, "]") > start;
  const serverClass = isBracketed ? UriClass.serverWithPercent : UriClass.server;
  const hasServerSigns = text.scan(start, end, serverClass) === end;
  const hasRegistrySigns = text.scan(start, end, UriClass.registryName) === end;
  if (!hasServerSigns) {
    return hasRegistrySigns ? end : text.fail();
  }
  try {
    const after = parseServer(text, start, end, hasRegistrySigns);
    return after < end && !hasRegistrySigns ? text.fail() : end;
  } catch (refusal) {
    if (refusal instanceof UriSyntaxError && hasRegistrySigns) {
      return end;
    }
    throw refusal;
  }
};

/** The place after a hierarchical part, `//authority`, a path and a query; it keeps the query it read. */
const parseHierarchical = (text: UriText, start: number, end: number, query: { text?: string }): number => {
  let place = start;
  if (text.isAt(place, end, "/") && text.isAt(place + 1, end, "/")) {
    place += 2;
    const authorityEnd = text.scanUntil(place, end, "/?#");
    if (authorityEnd > place) {
      place = parseAuthority(text, place, authorityEnd);
    } else if (authorityEnd >= end) {
      text.fail();
    }
  }
  const pathEnd = text.scanUntil(place, end, "?#");
  text.checkSigns(place, pathEnd, UriClass.path);
  place = pathEnd;
  if (text.isAt(place, end, "?")) {
    const queryEnd = text.scanUntil(place + 1, end, "#");
    text.checkSigns(place + 1, queryEnd, UriClass.uric);
    query.text = text.input.slice(place + 1, queryEnd);
    place = queryEnd;
  }
  return place;
};

/** The place after the part of a URI that names a scheme: an opaque part or a hierarchical one. */
const parseAfterScheme = (text: UriText, start: number, end: number, query: { text?: string }): number => {
  if (text.isAt(start, end, "/")) {
    return parseHierarchical(text, start, end, query);
  }
  const opaqueEnd = text.scanUntil(start, end, "#");
  if (opaqueEnd <= start) {
    text.fail();
  }
  text.checkSigns(start, opaqueEnd, UriClass.uric);
  return opaqueEnd;
};

/**
 * A URI as `new java.net.URI(text)` reads it, a port of its parser of RFC 2396 with Java's deviations, or none
 * where it throws `URISyntaxException`. Each place counts UTF-16 units, as Java's `charAt` does.
 */
export const parsedUriOf = (input: string): ParsedUri | undefined => {
  const text = new UriText(input);
  const end = input.length;
  const query: { text?: string } = {};
  try {
    const schemeEnd = text.scanUntil(0, end, ":", "/?#");
    const isAbsolute = schemeEnd >= 0 && text.isAt(schemeEnd, end, ":");
    if (isAbsolute) {
      text.checkSigns(0, 1, UriClass.alpha);
      text.checkSigns(1, schemeEnd, UriClass.scheme);
    }
    let place = isAbsolute
      ? parseAfterScheme(text, schemeEnd + 1, end, query)
      : parseHierarchical(text, 0, end, query);
    let fragment: string | undefined;
    if (text.isAt(place, end, "#")) {
      text.checkSigns(place + 1, end, UriClass.uric);
      fragment = input.slice(place + 1);
      place = end;
    }
    return place < end ? text.fail() : { isAbsolute, query: query.text, fragment };
  } catch (refusal) {
    if (refusal instanceof UriSyntaxError) {
      return undefined;
    }
    throw refusal;
  }
};

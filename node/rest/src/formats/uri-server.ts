import { isOfClass, UriClass } from "./uri-classes.ts";
import { parseIpv4Address } from "./uri-ipv4.ts";
import { parseIpv6Reference } from "./uri-ipv6.ts";
import type { UriText } from "./uri-text.ts";

const MOST_PORT = 2 ** 31 - 1;

/** The place after a hostname of labels, as `URI.parseHostname` reads it; a lenient read stops at a foreign sign. */
const parseHostname = (text: UriText, start: number, end: number, isLenient: boolean): number => {
  let place = start;
  let lastLabel = -1;
  while (place < end) {
    const afterLabel = text.scan(place, end, UriClass.alphanumeric);
    if (afterLabel <= place) {
      break;
    }
    lastLabel = place;
    place = text.scan(afterLabel, end, UriClass.alphanumericOrDash);
    if (place > afterLabel && text.input.charAt(place - 1) === "-") {
      text.fail();
    }
    const afterDot = text.scanSign(place, end, ".");
    if (afterDot <= place) {
      break;
    }
    place = afterDot;
  }
  if (place < end && !text.isAt(place, end, ":")) {
    return isLenient ? place : text.fail();
  }
  const isLabel =
    lastLabel >= 0 && (lastLabel === start || isOfClass(text.input.charCodeAt(lastLabel), UriClass.alpha));
  return isLabel ? place : text.fail();
};

/** The place after an IPv6 reference in brackets with an optional zone, as `URI.parseServer` reads it. */
const parseBracketed = (text: UriText, start: number, end: number): number => {
  const close = text.scanUntil(start, end, "]", "/?#");
  if (close <= start || !text.isAt(close, end, "]")) {
    return text.fail();
  }
  const zone = text.scanUntil(start, close, "%");
  parseIpv6Reference(text, start, zone);
  if (zone < close) {
    if (zone + 1 === close) {
      text.fail();
    }
    text.checkSigns(zone + 1, close, UriClass.scopeId);
  }
  return close + 1;
};

/** The place after a port of digits that an int holds, or the place itself where none stands. */
const parsePort = (text: UriText, start: number, end: number): number => {
  const portEnd = text.scanUntil(start, end, "/");
  if (portEnd > start) {
    text.checkSigns(start, portEnd, UriClass.digit);
    if (Number(text.input.slice(start, portEnd)) > MOST_PORT) {
      text.fail();
    }
  }
  return portEnd;
};

/**
 * The place after a server authority, user information, host and port, as `URI.parseServer` reads it. A lenient
 * read gives up at a sign the host cannot hold, so the authority may still be read as a registry name.
 */
export const parseServer = (text: UriText, start: number, end: number, isLenient: boolean): number => {
  const at = text.scanUntil(start, end, "@", "/?#");
  let place = start;
  if (at >= start && text.isAt(at, end, "@")) {
    text.checkSigns(start, at, UriClass.userInfo);
    place = at + 1;
  }
  if (text.isAt(place, end, "[")) {
    place = parseBracketed(text, place + 1, end);
  } else {
    const afterAddress = parseIpv4Address(text, place, end);
    place = afterAddress <= place ? parseHostname(text, place, end, isLenient) : afterAddress;
  }
  if (text.isAt(place, end, ":")) {
    place = parsePort(text, place + 1, end);
  } else if (place < end && isLenient) {
    return place;
  }
  return place < end ? text.fail() : place;
};

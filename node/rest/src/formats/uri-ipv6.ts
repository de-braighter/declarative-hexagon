import { UriClass } from "./uri-classes.ts";
import { takeIpv4Address } from "./uri-ipv4.ts";
import type { UriText } from "./uri-text.ts";

const MOST_GROUP_DIGITS = 4;
const BYTES_OF_GROUP = 2;
const BYTES_OF_IPV4 = 4;
const BYTES_OF_ADDRESS = 16;

/** The bytes that an IPv6 reference counted so far, as `URI.Parser` keeps them in `ipv6byteCount`. */
interface Count {
  bytes: number;
}

/** The place after the hex group that starts at a place, or the place itself; it fails on more than four digits. */
const scanGroup = (text: UriText, place: number, end: number, count: Count): number => {
  const after = text.scan(place, end, UriClass.hex);
  if (after > place + MOST_GROUP_DIGITS) {
    text.fail();
  }
  count.bytes += BYTES_OF_GROUP;
  return after;
};

/** The place after hex groups and their single colons, or -1 where none or an IPv4 address starts, as `scanHexSeq`. */
const scanHexSequence = (text: UriText, start: number, end: number, count: Count): number => {
  const first = text.scan(start, end, UriClass.hex);
  if (first <= start || text.isAt(first, end, ".")) {
    return -1;
  }
  let place = scanGroup(text, start, end, count);
  while (text.isAt(place, end, ":") && !text.isAt(place + 1, end, ":")) {
    const after = text.scan(place + 1, end, UriClass.hex);
    if (after <= place + 1) {
      text.fail();
    }
    if (text.isAt(after, end, ".")) {
      return place;
    }
    place = scanGroup(text, place + 1, end, count);
  }
  return place;
};

/** The place after the groups behind `::`, ended by an IPv4 address or not, as `URI.scanHexPost` reads them. */
const scanHexPost = (text: UriText, start: number, end: number, count: Count): number => {
  if (start === end) {
    return start;
  }
  const after = scanHexSequence(text, start, end, count);
  if (after > start && !text.isAt(after, end, ":")) {
    return after;
  }
  count.bytes += BYTES_OF_IPV4;
  return takeIpv4Address(text, after > start ? after + 1 : start, end);
};

/** The place after the groups of an IPv6 reference before any `::`, and whether `::` follows. */
const scanHead = (
  text: UriText,
  start: number,
  end: number,
  count: Count,
): { place: number; isCompressed: boolean } => {
  const after = scanHexSequence(text, start, end, count);
  const groupsEnd = Math.max(after, start);
  if (text.isAt(groupsEnd, end, "::")) {
    return { place: scanHexPost(text, groupsEnd + 2, end, count), isCompressed: true };
  }
  if (after > start && text.isAt(after, end, ":")) {
    count.bytes += BYTES_OF_IPV4;
    return { place: takeIpv4Address(text, after + 1, end), isCompressed: false };
  }
  return { place: groupsEnd, isCompressed: false };
};

/** Fails unless an IPv6 reference fills a place from a start to an end, as `URI.parseIPv6Reference` checks it. */
export const parseIpv6Reference = (text: UriText, start: number, end: number): void => {
  const count: Count = { bytes: 0 };
  const { place, isCompressed } = scanHead(text, start, end, count);
  const isWhole = place >= end && count.bytes <= BYTES_OF_ADDRESS;
  if (!isWhole || (isCompressed ? count.bytes === BYTES_OF_ADDRESS : count.bytes < BYTES_OF_ADDRESS)) {
    text.fail();
  }
};

import { UriClass } from "./uri-classes.ts";
import type { UriText } from "./uri-text.ts";

const SIGNIFICANT_DIGITS_OF_BYTE = 3;
const MOST_BYTE = 255;
const BYTES = 4;

/** The place after a decimal byte, or the start where none stands or it is past 255, as `URI.scanByte` reads it. */
const scanByte = (text: UriText, start: number, end: number): number => {
  const after = text.scan(start, end, UriClass.digit);
  if (after <= start) {
    return after;
  }
  let significant = start;
  while (text.scanSign(significant, after, "0") > significant) {
    significant += 1;
  }
  const digits = after - significant;
  if (digits < SIGNIFICANT_DIGITS_OF_BYTE) {
    return after;
  }
  const isByte = digits === SIGNIFICANT_DIGITS_OF_BYTE && Number(text.input.slice(start, after)) <= MOST_BYTE;
  return isByte ? after : start;
};

/** The place after four bytes and their dots, or none where they do not end the run of digits and dots. */
const scanBytes = (text: UriText, start: number, end: number): number | undefined => {
  let place = start;
  for (let byte = 0; byte < BYTES; byte += 1) {
    const afterDot = byte === 0 ? place : text.scanSign(place, end, ".");
    const afterByte = afterDot > place || byte === 0 ? scanByte(text, afterDot, end) : afterDot;
    if (afterByte <= afterDot) {
      return undefined;
    }
    place = afterByte;
  }
  return place < end ? undefined : place;
};

/**
 * The place after an IPv4 address, as `URI.scanIPv4Address` reads it, or -1. A strict scan needs the digits and
 * dots to reach the end and fails on a malformed address; a lenient one answers -1 for it.
 */
export const scanIpv4Address = (text: UriText, start: number, end: number, isStrict: boolean): number => {
  const run = text.scan(start, end, UriClass.digitOrDot);
  if (run <= start || (isStrict && run !== end)) {
    return -1;
  }
  const after = scanBytes(text, start, run);
  if (after !== undefined) {
    return after;
  }
  return isStrict ? text.fail() : -1;
};

/** The place after an IPv4 address that must stand there, as `URI.takeIPv4Address` reads it. */
export const takeIpv4Address = (text: UriText, start: number, end: number): number => {
  const after = scanIpv4Address(text, start, end, true);
  return after <= start ? text.fail() : after;
};

/** The place after an IPv4 address as a host, followed by a port or nothing, or -1, as `URI.parseIPv4Address` reads it. */
export const parseIpv4Address = (text: UriText, start: number, end: number): number => {
  const after = scanIpv4Address(text, start, end, false);
  if (after > start && after < end && text.input.charAt(after) !== ":") {
    return -1;
  }
  return after;
};

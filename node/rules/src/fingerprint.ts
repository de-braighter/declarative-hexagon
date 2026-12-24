import { createHash } from "node:crypto";
import { type Data, isMapping } from "./document.ts";

const ESCAPES: ReadonlyMap<number, string> = new Map([
  [0x22, '\\"'],
  [0x5c, "\\\\"],
  [0x08, "\\b"],
  [0x0c, "\\f"],
  [0x0a, "\\n"],
  [0x0d, "\\r"],
  [0x09, "\\t"],
]);
const FIRST_PRINTED = 0x20;
const LAST_PRINTED = 0x7e;
const HEX = 16;
const HEX_DIGITS = 4;

/** One UTF-16 code unit as Java's RuleFingerprint writes it: itself, a short escape, or `\u` and lowercase hex. */
function unitTextOf(unit: number): string {
  const shortEscape = ESCAPES.get(unit);
  if (shortEscape !== undefined) {
    return shortEscape;
  }
  if (unit < FIRST_PRINTED || unit > LAST_PRINTED) {
    return `\\u${unit.toString(HEX).padStart(HEX_DIGITS, "0")}`;
  }
  return String.fromCharCode(unit);
}

// Written by code unit, not by JSON.stringify, which keeps every character above U+007E as it is.
function quotedOf(text: string): string {
  let quoted = '"';
  for (let index = 0; index < text.length; index += 1) {
    quoted += unitTextOf(text.charCodeAt(index));
  }
  return `${quoted}"`;
}

/** Orders names by their code points, as Java's KEY_ORDER does; the default sort of JavaScript compares code units. */
export function compareByCodePoints(first: string, second: string): number {
  const firstPoints = [...first].map((character) => character.codePointAt(0) ?? 0);
  const secondPoints = [...second].map((character) => character.codePointAt(0) ?? 0);
  const length = Math.min(firstPoints.length, secondPoints.length);
  for (let index = 0; index < length; index += 1) {
    const difference = (firstPoints[index] ?? 0) - (secondPoints[index] ?? 0);
    if (difference !== 0) {
      return difference;
    }
  }
  return firstPoints.length - secondPoints.length;
}

/** The canonical JSON of a document's data: texts quoted, lists in order, members sorted by code points. */
export function canonicalJsonOf(data: Data): string {
  if (typeof data === "string") {
    return quotedOf(data);
  }
  if (isMapping(data)) {
    const names = [...data.keys()].sort(compareByCodePoints);
    return `{${names.map((name) => `${quotedOf(name)}:${canonicalJsonOf(data.get(name) ?? "")}`).join(",")}}`;
  }
  return `[${data.map(canonicalJsonOf).join(",")}]`;
}

/** The fingerprint of data: SHA-256 of its canonical JSON in UTF-8, in lowercase hex. */
export const fingerprintOf = (data: Data): string =>
  createHash("sha256").update(canonicalJsonOf(data), "utf8").digest("hex");

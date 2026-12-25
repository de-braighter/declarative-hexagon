import { isList, isObject, type Json, noteWritten, writtenOf } from "@de-braighter/hexagon-core";

/** The deepest nesting of arrays and objects that Jackson's reader takes, as its StreamReadConstraints set it. */
const MOST_NESTING = 1000;

const QUOTE = '"';
const BACKSLASH = "\\";
const WHITE_SPACE = new Set([" ", "\t", "\n", "\r"]);
/** What ends a number, true, false or null. */
const AFTER_A_SCALAR = new Set([",", "]", "}", " ", "\t", "\n", "\r"]);

/** What Jackson refuses of a text that JSON.parse has taken. */
export class RefusedByJackson extends Error {}

/**
 * Follows a text that JSON.parse has read into this value, as Jackson reads it: it refuses a name twice in one
 * object, as STRICT_DUPLICATE_DETECTION does, and arrays and objects nested deeper than Jackson takes, and notes the
 * names of each object in the order of the text, which JSON.parse loses for a name such as "1".
 */
export const followJackson = (text: string, value: Json): void => {
  walk(text, skipped(text, 0), value, 0);
};

/** The position after the value that starts here. */
const walk = (text: string, position: number, value: Json | undefined, depth: number): number => {
  const sign = text.charAt(position);
  if (sign === "{" || sign === "[") {
    if (depth + 1 > MOST_NESTING) {
      throw new RefusedByJackson("nested too deep");
    }
    return sign === "{"
      ? objectEndOf(text, position, value, depth + 1)
      : listEndOf(text, position, value, depth + 1);
  }
  if (sign === QUOTE) {
    return stringEndOf(text, position);
  }
  return scalarEndOf(text, position);
};

const objectEndOf = (text: string, opening: number, value: Json | undefined, depth: number): number => {
  const names: string[] = [];
  let position = skipped(text, opening + 1);
  while (text.charAt(position) === QUOTE) {
    position = afterMemberOf(text, position, value, depth, names);
  }
  if (isObject(value)) {
    noteWritten(value, { names, decimalTexts: writtenOf(value).decimalTexts });
  }
  return position + 1;
};

/** The position of the next name, or of the closing brace, after the member that starts here. */
const afterMemberOf = (
  text: string,
  start: number,
  value: Json | undefined,
  depth: number,
  names: string[],
): number => {
  const end = stringEndOf(text, start);
  // The slice is a string of JSON that JSON.parse has already read once, so it gives a text.
  const parsed: unknown = JSON.parse(text.slice(start, end));
  const name = typeof parsed === "string" ? parsed : "";
  if (names.includes(name)) {
    throw new RefusedByJackson(`the name ${name} twice`);
  }
  names.push(name);
  const colon = skipped(text, end);
  const after = skipped(
    text,
    walk(text, skipped(text, colon + 1), isObject(value) ? value[name] : undefined, depth),
  );
  return text.charAt(after) === "," ? skipped(text, after + 1) : after;
};

const listEndOf = (text: string, opening: number, value: Json | undefined, depth: number): number => {
  const elements = isList(value) ? value : [];
  let position = skipped(text, opening + 1);
  for (let index = 0; text.charAt(position) !== "]"; index += 1) {
    position = afterElementOf(text, position, elements[index], depth);
  }
  return position + 1;
};

const afterElementOf = (text: string, start: number, element: Json | undefined, depth: number): number => {
  const after = skipped(text, walk(text, start, element, depth));
  return text.charAt(after) === "," ? skipped(text, after + 1) : after;
};

const stringEndOf = (text: string, opening: number): number => {
  let position = opening + 1;
  while (text.charAt(position) !== QUOTE) {
    position += text.charAt(position) === BACKSLASH ? 2 : 1;
  }
  return position + 1;
};

const scalarEndOf = (text: string, start: number): number => {
  let position = start;
  while (position < text.length && !AFTER_A_SCALAR.has(text.charAt(position))) {
    position += 1;
  }
  return position;
};

/** The position of the next sign that is no white space of JSON. */
const skipped = (text: string, start: number): number => {
  let position = start;
  while (WHITE_SPACE.has(text.charAt(position))) {
    position += 1;
  }
  return position;
};

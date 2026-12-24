import { require } from "./invalid.ts";

/** The most code points a rule document may hold, as SnakeYAML's `codePointLimit` sets it in Java. */
export const MAX_DOCUMENT_CODE_POINTS = 3_145_728;

/** The most aliases to a collection that a rule document may hold, as SnakeYAML's `maxAliasesForCollections`. */
export const MAX_COLLECTION_ALIASES = 50;
/** The most levels that collections of a document may nest, SnakeYAML's default (BOUNDS.md, §3.3). */
export const MAX_COLLECTION_NESTING = 50;

const LINE_FEED = 0xa;
const CARRIAGE_RETURN = 0xd;

// The printable ranges of SnakeYAML, without the line breaks NEL, U+2028 and U+2029 and the byte order mark,
// which YAML 1.1 and 1.2 read apart (docs/rules.md, the subset of YAML).
const PRINTABLE_RANGES: readonly (readonly [number, number])[] = [
  [0x20, 0x7e],
  [0xa0, 0x2027],
  [0x202a, 0xd7ff],
  [0xe000, 0xfefe],
  [0xff00, 0xfffd],
  [0x10000, 0x10ffff],
];

// A backslash before a slash: YAML 1.2 reads it as an escape, YAML 1.1 refuses it.
const DIVERGENT_ESCAPE = /\\\//;
// A carriage return that no line feed follows ends a line in YAML 1.1 only.
const LONE_CARRIAGE_RETURN = /\r(?!\n)/;

const isInRange = (point: number) => (range: readonly [number, number]) =>
  point >= range[0] && point <= range[1];

// A raw tab is refused: YAML 1.2 admits it as separation where YAML 1.1 refuses it; the escape \t stays.
const isAdmitted = (point: number): boolean =>
  point === LINE_FEED || point === CARRIAGE_RETURN || PRINTABLE_RANGES.some(isInRange(point));

/** Refuses a document outside the subset of YAML that every build reads alike, before any reader sees it. */
export function checkSource(source: string): void {
  let count = 0;
  for (const character of source) {
    require(isAdmitted(character.codePointAt(0) ?? 0), "special characters are not allowed");
    count += 1;
  }
  require(count <= MAX_DOCUMENT_CODE_POINTS, `a document beyond ${MAX_DOCUMENT_CODE_POINTS} code points`);
  require(!DIVERGENT_ESCAPE.test(source), "a backslash before a slash");
  require(!LONE_CARRIAGE_RETURN.test(source), "a carriage return without a line feed");
}

import { type Decision, Rational, type Value } from "../src/index.ts";

/** A line of archive.jsonl as JSON data. */
export type Line = Record<string, unknown>;
const NUMBER = "$number";
const RATIONAL_PARTS = 2;

/** Reads a line as JSON with every number kept as its text, since a line may nest past the order-keeping reader. */
export function lineOf(text: string): Line {
  const keepNumberText = (_name: string, value: unknown, context?: { source?: string }) =>
    typeof value === "number" ? { [NUMBER]: context?.source ?? String(value) } : value;
  return JSON.parse(text, keepNumberText);
}

/** A value of a line: `{"$number": "n/d"}` and every JSON number are the rationals they write. */
function lineValueOf(data: unknown): Value {
  if (data === null || typeof data === "boolean" || typeof data === "string") {
    return data;
  }
  if (Array.isArray(data)) {
    return Object.freeze(data.map(lineValueOf));
  }
  const members = Object.entries(data as object);
  const [only] = members;
  if (members.length === 1 && only?.[0] === NUMBER && typeof only[1] === "string") {
    return rationalOf(only[1]);
  }
  return new Map(members.map(([name, item]) => [name, lineValueOf(item)]));
}

function rationalOf(text: string): Rational {
  const parts = text.split("/");
  if (parts.length > RATIONAL_PARTS) {
    throw new Error(`a $number holds more than one /: ${text}`);
  }
  const [numerator = "", denominator = "1"] = parts;
  // As Java's harness reads it, by its integers: Rational.parse bounds the digits of a literal, which a fact of an
  // archive does not have.
  return new Rational(BigInt(numerator), BigInt(denominator));
}

/** A mapping of a line as the archive takes it; a null stays null, so the archive's own check sees it (C1). */
const mappingOf = (data: unknown): never => (data === null ? null : lineValueOf(data)) as never;

export function decisionOf(line: Line): Decision {
  return {
    release: line.release as string,
    documents: mappingOf(line.documents),
    selector: line.selector as string,
    facts: mappingOf(line.facts),
    result: lineValueOf(line.result ?? null),
    inputs: mappingOf(line.inputs),
    allow: (line.allow ?? null) as string | null,
    store: mappingOf(line.store),
  };
}

/** A value as JSON data: a rational as `{"$number": "n/d"}`, a mapping as an object. */
export function plainOf(value: unknown): unknown {
  if (value instanceof Rational) {
    const { numerator, denominator } = value;
    return { [NUMBER]: denominator === 1n ? `${numerator}` : `${numerator}/${denominator}` };
  }
  if (Array.isArray(value)) {
    return value.map(plainOf);
  }
  if (value instanceof Map) {
    return Object.fromEntries([...value].map(([name, item]) => [name, plainOf(item)]));
  }
  return value;
}

/** JSON text with the members of every object sorted, so mappings compare without order (ARCHIVE.md C5). */
export function sortedTextOf(value: unknown): string {
  if (Array.isArray(value)) {
    return `[${value.map(sortedTextOf).join(",")}]`;
  }
  if (typeof value === "object" && value !== null) {
    const entries = Object.entries(value).sort(([left], [right]) => (left < right ? -1 : 1));
    return `{${entries.map(([name, item]) => `${JSON.stringify(name)}:${sortedTextOf(item)}`).join(",")}}`;
  }
  return JSON.stringify(value);
}

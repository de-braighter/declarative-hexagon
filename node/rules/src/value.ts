import { InvalidRule, require } from "./invalid.ts";
import { Rational } from "./rational.ts";

/** A value of the rule language. A record keeps the order of its fields; null and an absent field differ. */
export type Value = Rational | boolean | string | null | readonly Value[] | RecordValue;
export type RecordValue = ReadonlyMap<string, Value>;

export const isRecord = (value: Value): value is RecordValue => value instanceof Map;
export const isList = (value: Value): value is readonly Value[] => Array.isArray(value);

export function rationalOf(value: Value): Rational {
  require(value instanceof Rational, "expected number");
  return value;
}

export function booleanOf(value: Value): boolean {
  require(typeof value === "boolean", "expected boolean");
  return value;
}

export function textOf(value: Value): string {
  require(typeof value === "string", "expected string");
  return value;
}

export function recordOf(value: Value): RecordValue {
  require(isRecord(value), "expected object");
  return value;
}

export function listOf(value: Value): readonly Value[] {
  require(isList(value), "expected array");
  return value;
}

const equalLists = (left: readonly Value[], right: readonly Value[]): boolean =>
  left.length === right.length && left.every((item, position) => equalValues(item, right[position] ?? null));

function equalRecords(left: RecordValue, right: RecordValue): boolean {
  if (left.size !== right.size) {
    return false;
  }
  return [...left].every(([name, item]) => right.has(name) && equalValues(item, right.get(name) ?? null));
}

/** Equality as Java's Objects.equals sees the same values: exact numbers, texts by code units. */
export function equalValues(left: Value, right: Value): boolean {
  if (left instanceof Rational && right instanceof Rational) {
    return left.equals(right);
  }
  if (isList(left) && isList(right)) {
    return equalLists(left, right);
  }
  if (isRecord(left) && isRecord(right)) {
    return equalRecords(left, right);
  }
  return left === right;
}

/** A number of JSON as its source text, read into a rational only when a rule binds it. */
export class NumberText {
  readonly text: string;

  constructor(text: string) {
    this.text = text;
  }
}

/** Facts read from JSON text: a number keeps every digit of its source until a rule reads it. */
export function factsOf(json: string): unknown {
  const reviver = (_key: string, value: unknown, context?: { source?: string }): unknown =>
    typeof value === "number" ? new NumberText(context?.source ?? String(value)) : value;
  return JSON.parse(json, reviver);
}

/** A value from data that a parser of JSON gave; a number must be exact, as a rational or its text. */
export function ruleValueOf(data: unknown): Value {
  if (data === null || typeof data === "boolean" || typeof data === "string" || data instanceof Rational) {
    return data;
  }
  if (data instanceof NumberText) {
    return Rational.parse(data.text);
  }
  if (Array.isArray(data)) {
    return Object.freeze(data.map(ruleValueOf));
  }
  if (typeof data === "object") {
    return new Map(Object.entries(data).map(([name, item]) => [name, ruleValueOf(item)]));
  }
  throw new InvalidRule("expected JSON data");
}

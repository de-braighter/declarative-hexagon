import type { Json } from "@de-braighter/hexagon-core";
import { Rational } from "../rational.ts";
import type { Type } from "../type.ts";
import { integerAt, jsonAt, textAt } from "./json-values.ts";

/** Whether every value that a property's schema admits is one that the rule input's contract admits too. */
export function satisfies(schema: Json, expected: Type): boolean {
  if (expected.choices.length > 0 && !hasChoicesWithin(jsonAt(schema, "enum"), expected.choices)) {
    return false;
  }
  const isBounded =
    isBoundWithin(schema, ["minimum", "exclusiveMinimum"], expected.minimum, isAtLeast) &&
    isBoundWithin(schema, ["maximum", "exclusiveMaximum"], expected.maximum, isAtMost);
  if (!isBounded) {
    return false;
  }
  if (expected.minLength !== null && integerAt(schema, "minLength", 0) < expected.minLength) {
    return false;
  }
  return expected.maxLength === null || isMaxLengthWithin(schema, expected.maxLength);
}

function hasChoicesWithin(labels: Json | undefined, choices: readonly string[]): boolean {
  return (
    Array.isArray(labels) &&
    labels.length > 0 &&
    labels.every((label: Json) => typeof label === "string" && choices.includes(label))
  );
}

const isAtLeast = (value: Rational, limit: Rational): boolean => value.compare(limit) >= 0;
const isAtMost = (value: Rational, limit: Rational): boolean => value.compare(limit) <= 0;

/** Whether the schema bounds the value on this side at least as tightly as the contract, inclusive or exclusive. */
function isBoundWithin(
  schema: Json,
  keywords: readonly string[],
  expected: string | null,
  isWithin: (value: Rational, limit: Rational) => boolean,
): boolean {
  if (expected === null) {
    return true;
  }
  const limit = Rational.parse(expected);
  return keywords
    .filter((keyword) => typeof jsonAt(schema, keyword) === "number")
    .some((keyword) => isWithin(Rational.parse(textAt(schema, keyword)), limit));
}

function isMaxLengthWithin(schema: Json, maximum: number): boolean {
  return jsonAt(schema, "maxLength") !== undefined && integerAt(schema, "maxLength", 0) <= maximum;
}

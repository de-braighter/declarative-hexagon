import { isDecimalAt, type Json } from "@de-braighter/hexagon-core";
import { Rational } from "../rational.ts";
import { Kind, type Type } from "../type.ts";
import { jsonAt, textAt } from "./json-values.ts";

/** @param schemas what limits the value together, so one of them is enough for each limit of the rule */
export function isWithin(schemas: readonly Json[], schema: Json | undefined, expected: Type): boolean {
  const isInteger = textAt(schema, "type") === Kind.integer;
  const { choices, minimum, maximum, minLength, maxLength } = expected;
  return (
    (choices.length === 0 || schemas.some((one) => hasChoicesWithin(jsonAt(one, "enum"), choices))) &&
    (minimum === null || schemas.some((one) => isBoundWithin(one, LOWER, isInteger, minimum))) &&
    (maximum === null || schemas.some((one) => isBoundWithin(one, UPPER, isInteger, maximum))) &&
    (minLength === null || schemas.some((one) => (lengthAt(one, "minLength") ?? 0) >= minLength)) &&
    (maxLength === null || schemas.some((one) => isMaxLengthWithin(one, maxLength)))
  );
}

const hasChoicesWithin = (labels: Json | undefined, choices: readonly string[]): boolean =>
  Array.isArray(labels) &&
  labels.length > 0 &&
  labels.every((label: Json) => typeof label === "string" && choices.includes(label));

const isMaxLengthWithin = (schema: Json, maximum: number): boolean => {
  const length = lengthAt(schema, "maxLength");
  return length !== undefined && length <= maximum;
};

/** A length that is no whole number limits no request, so it is none. One written as 10.0 is whole. */
const lengthAt = (schema: Json, keyword: string): number | undefined => {
  const length = jsonAt(schema, keyword);
  return typeof length === "number" && Rational.parse(textAt(schema, keyword)).isInteger()
    ? length
    : undefined;
};

/** A side of a range: its keywords, the step to the first integer inside an exclusive bound, and the comparison. */
interface Side {
  readonly inclusive: string;
  readonly exclusive: string;
  readonly step: Rational;
  readonly isInside: (value: Rational, limit: Rational) => boolean;
}

const LOWER: Side = {
  inclusive: "minimum",
  exclusive: "exclusiveMinimum",
  step: Rational.of(1),
  isInside: (value, limit) => value.compare(limit) >= 0,
};
const UPPER: Side = {
  inclusive: "maximum",
  exclusive: "exclusiveMaximum",
  step: Rational.of(-1),
  isInside: (value, limit) => value.compare(limit) <= 0,
};

/** Whether the schema bounds the value on this side at least as tightly as the rule. */
function isBoundWithin(schema: Json, side: Side, isInteger: boolean, expected: string): boolean {
  const limit = Rational.parse(expected);
  const exclusive = boundAt(schema, side.exclusive);
  const isWholeBound = exclusive !== undefined && isWholeAt(schema, side.exclusive);
  const first = isInteger && isWholeBound ? exclusive.add(side.step) : undefined;
  return [boundAt(schema, side.inclusive), exclusive, first].some(
    (value) => value !== undefined && side.isInside(value, limit),
  );
}

const boundAt = (schema: Json, keyword: string): Rational | undefined =>
  typeof jsonAt(schema, keyword) === "number" ? Rational.parse(textAt(schema, keyword)) : undefined;

/** Whether a number is written as an integer, which 4.0 is not. */
const isWholeAt = (schema: Json, keyword: string): boolean =>
  Number.isInteger(jsonAt(schema, keyword)) && !isDecimalAt(schema, keyword);

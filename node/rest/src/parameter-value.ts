import { bigDecimalTextOf, type Json, SchemaType } from "@de-braighter/hexagon-core";
import { invalidPropertyProblemOf } from "@de-braighter/hexagon-flow";

/** A query parameter as its declared type reads it, and the decimal text a number keeps beside it. */
export interface ParameterValue {
  readonly value: Json;
  readonly decimalText?: string;
  /** The digits of a whole number that a JavaScript number cannot hold exactly. */
  readonly integerText?: string;
}

/** What Long.parseLong takes: a sign and digits. */
const LONG_TEXT = /^[+-]?\d+$/;
/** What new BigDecimal takes: a sign, digits with a point, and an exponent. */
const DECIMAL_TEXT = /^[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?$/;
const LEAST_LONG = -(2n ** 63n);
const MOST_LONG = 2n ** 63n - 1n;

/** What arrives over HTTP is text; this is the value of the type that the contract declares. */
export const parameterValueOf = (name: string, type: string, text: string): ParameterValue => {
  switch (type) {
    case SchemaType.integer: {
      const long = longOf(name, text);
      const value = Number(long);
      return Number.isSafeInteger(value) ? { value } : { value, integerText: String(long) };
    }
    case SchemaType.number:
      return decimalOf(name, text);
    case SchemaType.boolean:
      return { value: booleanOf(name, text) };
    default:
      return { value: text };
  }
};

const mistakeOf = (name: string, type: string): Error =>
  invalidPropertyProblemOf(name, `must be of type ${type}`);

const longOf = (name: string, text: string): bigint => {
  const long = LONG_TEXT.test(text) ? BigInt(text) : undefined;
  if (long === undefined || long < LEAST_LONG || long > MOST_LONG) {
    throw mistakeOf(name, SchemaType.integer);
  }
  return long;
};

const decimalOf = (name: string, text: string): ParameterValue => {
  if (!DECIMAL_TEXT.test(text)) {
    throw mistakeOf(name, SchemaType.number);
  }
  return { value: Number(text), decimalText: bigDecimalTextOf(text) };
};

const booleanOf = (name: string, text: string): boolean => {
  if (text === "true" || text === "false") {
    return text === "true";
  }
  throw mistakeOf(name, SchemaType.boolean);
};

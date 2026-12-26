import {
  bigDecimalTextOf,
  type Json,
  type JsonObject,
  noteIntegerText,
  noteWritten,
  objectOfMembers,
} from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";
import { Rational } from "../rational.ts";
import { Kind } from "../type.ts";
import type { Value } from "../value.ts";
import { decimalTextOf, type RuleOutput } from "./outputs.ts";

/**
 * The outputs of a rule by their property, as an item holds them and as Java's RuleBinding.outputNode writes them:
 * an integer as a long and a number as a decimal, each with every digit.
 */
export const jsonOfOutputs = (
  outputs: ReadonlyMap<string, RuleOutput>,
  values: ReadonlyMap<string, Value>,
): JsonObject => {
  const object = objectOfMembers([...values].map(([property, value]) => [property, jsonOf(value)]));
  const decimalTexts = new Map<string, string>();
  for (const [property, value] of values) {
    if (!(value instanceof Rational)) {
      continue;
    }
    const text = decimalTextOf(value);
    if (outputs.get(property)?.target.kind === Kind.number) {
      decimalTexts.set(property, bigDecimalTextOf(text));
    } else if (!Number.isSafeInteger(Number(text))) {
      noteIntegerText(object, property, text);
    }
  }
  noteWritten(object, { names: [...values.keys()], decimalTexts });
  return object;
};

const jsonOf = (value: Value): Json => {
  if (value instanceof Rational) {
    return Number(decimalTextOf(value));
  }
  const isScalar = typeof value === "string" || typeof value === "boolean";
  require(isScalar, "Missing or unsupported scalar rule output");
  return value;
};

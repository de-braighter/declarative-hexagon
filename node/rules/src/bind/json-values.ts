import type { Entry, Json } from "@de-braighter/hexagon-core";
import { InvalidRule } from "../invalid.ts";
import { Rational } from "../rational.ts";
import { Kind } from "../type.ts";
import type { Value } from "../value.ts";

/**
 * Readers of the contract and the weave file as Java's Jackson reads them. The core reads a number as a number of
 * JavaScript, so a number of more than 17 digits, or a fraction written as `5.0`, may read otherwise here (BIND.md).
 */
export type JsonObject = { readonly [name: string]: Json };

export const isObject = (value: Json | undefined): value is JsonObject =>
  typeof value === "object" && value !== null && !Array.isArray(value);

/** The member of an object, as Jackson's path reads it: undefined where there is none. */
export const jsonAt = (value: Json | undefined, name: string): Json | undefined =>
  isObject(value) && Object.hasOwn(value, name) ? value[name] : undefined;

/** As Jackson's asText: a scalar as its text, null as "null", anything else as an empty text. */
export function textOfJson(value: Json | undefined): string {
  if (typeof value === "string") {
    return value;
  }
  if (typeof value === "number" || typeof value === "boolean") {
    return String(value);
  }
  return value === null ? "null" : "";
}

export const textAt = (value: Json | undefined, name: string): string => textOfJson(jsonAt(value, name));

/** As Jackson's asBoolean: true, the text "true", or an integer other than 0. */
export function isBooleanAt(value: Json | undefined, name: string): boolean {
  const member = jsonAt(value, name);
  return (
    member === true ||
    (typeof member === "string" && member.trim() === "true") ||
    (typeof member === "number" && Number.isInteger(member) && member !== 0)
  );
}

const INT_BITS = 32;
const DIGITS = /^[+-]?[0-9]+$/;
const DECIMAL = /^[+-]?(?:[0-9]+\.?[0-9]*|\.[0-9]+)(?:[eE][+-]?[0-9]+)?[fFdD]?$|^[+-]?(?:Infinity|NaN)$/;
const INT_MIN = -(2 ** (INT_BITS - 1));
const INT_MAX = 2 ** (INT_BITS - 1) - 1;

/** Java's cast of a double to an int: cut to its integer part, held within the range, NaN as 0. */
const castOf = (number: number): number =>
  Number.isNaN(number) ? 0 : Math.min(INT_MAX, Math.max(INT_MIN, Math.trunc(number)));

/** As Jackson's NumberInput.parseAsInt: digits as an int or the default on overflow, a decimal by Java's cast. */
function integerOfText(text: string, fallback: number): number {
  const trimmed = text.trim();
  if (DIGITS.test(trimmed)) {
    const number = Number(trimmed);
    return number >= INT_MIN && number <= INT_MAX ? number : fallback;
  }
  return DECIMAL.test(trimmed) ? castOf(Number(trimmed.replace(/[fFdD]$/, ""))) : fallback;
}

/**
 * As Jackson's asInt with a default: a number cut to its integer part and wrapped to 32 bits, as BigDecimal's
 * intValue does; a text parsed; a Boolean as 1 or 0; anything else the default.
 */
export const integerAt = (value: Json | undefined, name: string, fallback: number): number => {
  const member = jsonAt(value, name);
  if (typeof member === "number") {
    return Number.isFinite(member) ? Number(BigInt.asIntN(INT_BITS, BigInt(Math.trunc(member)))) : fallback;
  }
  if (typeof member === "string") {
    return integerOfText(member, fallback);
  }
  if (typeof member === "boolean") {
    return member ? 1 : 0;
  }
  return fallback;
};

/** Whether the item schema of the entry names the property under `required`. */
export function isRequiredIn(entry: Entry, property: string): boolean {
  const required = jsonAt(entry.schema, "required");
  return Array.isArray(required) && required.some((name: Json) => textOfJson(name) === property);
}

/** The type a fixed fact of the weave file has, as Java names it for a JsonLogic input. */
export function kindOf(fact: Json): Kind {
  if (typeof fact === "string") {
    return Kind.string;
  }
  if (typeof fact === "boolean") {
    return Kind.boolean;
  }
  return typeof fact === "number" && Number.isInteger(fact) ? Kind.integer : Kind.number;
}

/** A scalar of the contract or the weave file as a rule value, as Java's RuleBinding.scalar reads it. */
export function scalarOf(value: Json | undefined): Value {
  if (typeof value === "number") {
    return Rational.parse(String(value));
  }
  if (typeof value === "string" || typeof value === "boolean") {
    return value;
  }
  throw new InvalidRule("Missing or unsupported scalar rule input");
}

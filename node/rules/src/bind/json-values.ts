import {
  textAt as coreTextAt,
  type Entry,
  isDecimalAt,
  isTrueAt,
  type Json,
  membersOf,
} from "@de-braighter/hexagon-core";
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

/** As Jackson's asText of a member, a decimal written as 1.0 included. */
export const textAt = (value: Json | undefined, key: string | number): string => coreTextAt(value, key);

/** As Jackson's asBoolean: true, the text "true", or a whole number other than 0, which 1.0 is not. */
export const isBooleanAt = (value: Json | undefined, name: string): boolean => isTrueAt(value, name);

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
export const isRequiredIn = (entry: Entry, property: string): boolean => requires(entry.schema, property);

/** Whether a schema names the property under `required`. */
export function requires(schema: Json | undefined, property: string): boolean {
  const required = jsonAt(schema, "required");
  return Array.isArray(required) && required.some((name: Json) => textOfJson(name) === property);
}

/** The type of a fixed fact of the weave file, as Java names it: 24.0 is a decimal, so a number. */
export const kindAt = (holder: Json | undefined, name: string): Kind =>
  isDecimalAt(holder, name) ? Kind.number : kindOf(jsonAt(holder, name) ?? null);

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

/** The member of a holder as a rule value; a number by the text of its file, so 24.000000000000000001 stays exact. */
export function scalarAt(holder: Json | undefined, name: string): Value {
  const value = jsonAt(holder, name);
  return typeof value === "number" ? Rational.parse(textAt(holder, name)) : scalarOf(value);
}

/** The member of a holder as a rule takes it, as Java's RuleBinding.fact. A list or an object goes in as a whole. */
export function factAt(holder: Json | undefined, name: string): Value {
  const value = jsonAt(holder, name);
  return Array.isArray(value) || isObject(value) ? insideOf(value) : scalarAt(holder, name);
}

/** A list or an object as a rule value; inside one, a null stays a null. */
function insideOf(value: readonly Json[] | JsonObject): Value {
  if (Array.isArray(value)) {
    return value.map((element: Json, position) => innerValueOf(value, position, element));
  }
  return new Map(membersOf(value).map(([name, member]) => [name, innerValueOf(value, name, member)]));
}

function innerValueOf(holder: Json, key: string | number, value: Json): Value {
  if (value === null) {
    return null;
  }
  if (Array.isArray(value) || isObject(value)) {
    return insideOf(value);
  }
  return typeof value === "number" ? Rational.parse(textAt(holder, key)) : scalarOf(value);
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

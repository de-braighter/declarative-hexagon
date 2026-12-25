import { ChunkRefusal } from "@de-braighter/hexagon-chunks";
import { Rational } from "@de-braighter/hexagon-rules";

/** What the runners of both builds answer for a step that the form of the cases does not allow. */
export const MALFORMED = "malformed case";
const INT_MIN = -2_147_483_648;
const INT_MAX = 2_147_483_647;

/** A step of a case and its answer, as JSON. */
export type Json = null | boolean | number | string | readonly Json[] | { readonly [member: string]: Json };
export type Step = { readonly [member: string]: Json };

export const textOf = (step: Step, member: string): string => {
  const value = step[member];
  if (typeof value !== "string") {
    throw new TypeError(MALFORMED);
  }
  return value;
};

/** A whole number that JSON of JavaScript reads exactly, as Java's runner asks of a limit and a revision. */
export const numberOf = (step: Step, member: string): number => {
  const value = step[member];
  if (typeof value !== "number" || !Number.isSafeInteger(value)) {
    throw new TypeError(MALFORMED);
  }
  return value;
};

/** Whether the JSON is an object; a list is none. */
export const isObject = (value: Json | undefined): value is Step =>
  value !== null && value !== undefined && typeof value === "object" && !Array.isArray(value);

export const stepOf = (value: Json | undefined): Step => {
  if (!isObject(value)) {
    throw new TypeError(MALFORMED);
  }
  return value;
};

export const stepsOf = (value: Json | undefined): readonly Step[] => {
  if (!Array.isArray(value)) {
    throw new TypeError(MALFORMED);
  }
  return value.map(stepOf);
};

/** The price of a case, or the store's own refusal for a text that is no decimal it can hold. */
export const priceOf = (price: string): Rational => {
  try {
    return Rational.parse(price);
  } catch {
    throw new ChunkRefusal("invalid price");
  }
};

/** A limit as Java's runner reads it: a whole number of 32 bits. */
export const limitOf = (step: Step): number => {
  const limit = numberOf(step, "limit");
  if (limit < INT_MIN || limit > INT_MAX) {
    throw new TypeError(MALFORMED);
  }
  return limit;
};

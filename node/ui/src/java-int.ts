import { type Json, textAt } from "@de-braighter/hexagon-core";
import { memberAt } from "./node-text.ts";

const BITS_OF_AN_INT = 32;

/**
 * A member as Jackson's asInt(fallback) reads it: a number cut to its whole part and then to the 32 bits of an
 * int, as Java's intValue cuts a long or a BigDecimal, a boolean as 1 or 0, and anything else as the fallback.
 */
export const javaIntAt = (holder: Json | undefined, key: string, fallback: number): number => {
  const value = memberAt(holder, key);
  if (typeof value === "boolean") {
    return value ? 1 : 0;
  }
  if (typeof value !== "number") {
    return fallback;
  }
  return Number(BigInt.asIntN(BITS_OF_AN_INT, wholePartOf(textAt(holder, key))));
};

/** The whole part of a decimal text such as 1.5E+3 or -2.7, cut toward zero. */
const wholePartOf = (text: string): bigint => {
  const [, sign = "", digits = "0", fraction = "", power = "0"] =
    /^([-+]?)(\d*)(?:\.(\d*))?(?:[eE]([-+]?\d+))?$/.exec(text) ?? [];
  const exponent = Number(power);
  const all = digits + fraction;
  const point = digits.length + exponent;
  // Ten to the power of 32 or more is a multiple of two to the power of 32, so its low 32 bits are none.
  if (point - all.length >= BITS_OF_AN_INT) {
    return 0n;
  }
  const whole = point <= 0 ? "0" : (all + "0".repeat(Math.max(0, point - all.length))).slice(0, point);
  const magnitude = BigInt(whole === "" ? "0" : whole);
  return sign === "-" ? -magnitude : magnitude;
};

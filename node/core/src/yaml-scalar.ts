import type { Json } from "./json.ts";

/**
 * The value of a plain scalar as the Java build reads it: Jackson resolves YAML 1.1's null, booleans, integers
 * in four bases and decimals, and keeps everything else as a text, such as 08, 1:20 or 2001-12-14.
 */
const NULLS = new Set(["", "~", "null", "Null", "NULL"]);
const TRUES = new Set(["true", "True", "TRUE", "yes", "Yes", "YES", "on", "On", "ON"]);
const FALSES = new Set(["false", "False", "FALSE", "no", "No", "NO", "off", "Off", "OFF"]);

const BINARY = /^([-+]?)0b(_*[01][01_]*)$/;
const HEXADECIMAL = /^([-+]?)0x(_*[0-9a-fA-F][0-9a-fA-F_]*)$/;
const OCTAL = /^([-+]?)0(_*[0-7][0-7_]*)$/;
const DECIMAL = /^[-+]?(0|[1-9][0-9_]*)$/;
/** YAML 1.1's float of SnakeYAML's resolver, which Jackson follows: a mantissa with a digit, then an exponent. */
const FRACTION = /^[-+]?(\.[0-9]+|[0-9_]+(\.[0-9_]*)?)([eE][-+]?[0-9]+)?$/;
/** A float in base 60, such as 1:30.5, which YAML 1.1 resolves as a number and BigDecimal cannot read. */
const SEXAGESIMAL_FRACTION = /^[-+]?[0-9][0-9_]*(:[0-5]?[0-9])+\.[0-9_]*$/;
/** Jackson reads a decimal as BigDecimal, which holds no infinity and no NaN, so the file is refused. */
const NOT_A_DECIMAL = /^[-+]?\.(inf|Inf|INF|nan|NaN|NAN)$/;

/** Thrown for a scalar that the Java build cannot read. */
export class UnreadableScalar extends Error {
  override readonly name = "UnreadableScalar";
}

export const plainValueOf = (text: string): Json => {
  if (NULLS.has(text)) {
    return null;
  }
  if (TRUES.has(text) || FALSES.has(text)) {
    return TRUES.has(text);
  }
  if (NOT_A_DECIMAL.test(text) || SEXAGESIMAL_FRACTION.test(text)) {
    throw new UnreadableScalar(`'${text}' is no number that the Java build can hold`);
  }
  const integer = integerOf(text);
  return integer === undefined ? (fractionOf(text) ?? text) : Number(integer);
};

/** The integer that a plain scalar writes, in every digit, or undefined where it writes none. */
export const integerOf = (text: string): bigint | undefined => {
  for (const [pattern, prefix] of [
    [BINARY, "0b"],
    [HEXADECIMAL, "0x"],
    [OCTAL, "0o"],
  ] as const) {
    const match = pattern.exec(text);
    if (match !== null) {
      const sign = match[1] === "-" ? -1n : 1n;
      return sign * BigInt(prefix + (match[2] ?? "").replaceAll("_", ""));
    }
  }
  return DECIMAL.test(text) ? BigInt(text.replaceAll("_", "")) : undefined;
};

const fractionOf = (text: string): number | undefined =>
  isDecimal(text) && integerOf(text) === undefined ? Number(text.replaceAll("_", "")) : undefined;

/** Whether a plain scalar is a decimal, such as 1.0 or 1e3, which Java holds as no whole number. */
export const isDecimal = (text: string): boolean =>
  /[0-9]/.test(text) &&
  (text.includes(".") || /[eE]/.test(text)) &&
  FRACTION.test(text) &&
  integerOf(text) === undefined;

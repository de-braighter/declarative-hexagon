import type { Json } from "./json.ts";

/**
 * The value of a plain scalar as the Java build reads it: Jackson resolves YAML 1.1's null, booleans, integers
 * in four bases and decimals, and keeps everything else as a text, such as 08, 1:20 or 2001-12-14.
 */
const NULLS = new Set(["", "~", "null", "Null", "NULL"]);
const TRUES = new Set(["true", "True", "TRUE", "yes", "Yes", "YES", "on", "On", "ON"]);
const FALSES = new Set(["false", "False", "FALSE", "no", "No", "NO", "off", "Off", "OFF"]);

const BINARY = /^([-+]?)0b([01_]+)$/;
const HEXADECIMAL = /^([-+]?)0x([0-9a-fA-F_]+)$/;
const OCTAL = /^([-+]?)0([0-7_]+)$/;
const DECIMAL = /^[-+]?(0|[1-9][0-9_]*)$/;
/** YAML 1.1's float of SnakeYAML's resolver, which Jackson follows: a mantissa with a digit, then an exponent. */
const FRACTION = /^[-+]?(\.[0-9]+|[0-9_]+(\.[0-9_]*)?)([eE][-+]?[0-9]+)?$/;
/** A float in base 60, such as 1:30.5, which YAML 1.1 resolves as a number and BigDecimal cannot read. */
const SEXAGESIMAL_FRACTION = /^[-+]?[0-9][0-9_]*(:[0-5]?[0-9])+\.[0-9_]*$/;
/** Jackson reads a decimal as BigDecimal, which holds no infinity and no NaN, so the file is refused. */
const NOT_A_DECIMAL = /^[-+]?\.(inf|Inf|INF|nan|NaN|NAN)$/;

const BASE_BINARY = 2;
const BASE_OCTAL = 8;
const BASE_HEXADECIMAL = 16;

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
  return integerOf(text) ?? fractionOf(text) ?? text;
};

const integerOf = (text: string): number | undefined => {
  for (const [pattern, base] of [
    [BINARY, BASE_BINARY],
    [HEXADECIMAL, BASE_HEXADECIMAL],
    [OCTAL, BASE_OCTAL],
  ] as const) {
    const match = pattern.exec(text);
    if (match !== null) {
      const sign = match[1] === "-" ? -1 : 1;
      return sign * Number.parseInt((match[2] ?? "").replaceAll("_", ""), base);
    }
  }
  return DECIMAL.test(text) ? Number(text.replaceAll("_", "")) : undefined;
};

const fractionOf = (text: string): number | undefined =>
  isDecimal(text) && integerOf(text) === undefined ? Number(text.replaceAll("_", "")) : undefined;

/** Whether a plain scalar is a decimal, such as 1.0 or 1e3, which Java holds as no whole number. */
export const isDecimal = (text: string): boolean =>
  /[0-9]/.test(text) &&
  (text.includes(".") || /[eE]/.test(text)) &&
  FRACTION.test(text) &&
  integerOf(text) === undefined;

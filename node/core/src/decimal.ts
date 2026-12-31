/**
 * Numbers as the Java build holds them: a decimal as a BigDecimal, which keeps every digit, and a whole number as a
 * long. A JavaScript number keeps neither, so the text of a decimal travels beside it (see the side table of core).
 */
const LITERAL = /^(-?)([0-9]*)(?:\.([0-9]*))?(?:[eE]([-+]?[0-9]+))?$/;

/** A number as its digits without leading or trailing zeros and the power of ten of its last digit. */
interface Exact {
  readonly isNegative: boolean;
  readonly digits: string;
  readonly exponent: number;
}

const exactOf = (text: string): Exact => {
  const [, sign = "", whole = "", fraction = "", power = "0"] = LITERAL.exec(text) ?? [];
  const all = `${whole}${fraction}`.replace(/^0+/, "");
  const digits = all.replace(/0+$/, "");
  const exponent = Number(power) - fraction.length + (all.length - digits.length);
  return { isNegative: sign === "-" && digits !== "", digits, exponent };
};

/** The text of a BigDecimal written plain, as Jackson writes it with WRITE_BIGDECIMAL_AS_PLAIN: 1E+2 is 100. */
export const plainTextOf = (text: string): string => {
  const { isNegative, digits, exponent } = exactOf(text);
  if (digits === "") {
    return "0";
  }
  const sign = isNegative ? "-" : "";
  if (exponent >= 0) {
    return `${sign}${digits}${"0".repeat(exponent)}`;
  }
  const padded = digits.padStart(1 - exponent, "0");
  return `${sign}${padded.slice(0, padded.length + exponent)}.${padded.slice(padded.length + exponent)}`;
};

/** The whole part of a number, cut toward zero as BigDecimal's longValue cuts it: -1.5 is -1. */
export const truncatedTextOf = (text: string): string => {
  const [whole = "0"] = plainTextOf(text).split(".");
  return whole === "-0" ? "0" : whole;
};

/** The count of digits before and after the point, as BigDecimal's precision less its scale and its scale. */
export const placesOf = (text: string): { readonly whole: number; readonly fraction: number } => {
  const { digits, exponent } = exactOf(text);
  return { whole: digits.length + exponent, fraction: -exponent };
};

/** Whether a number is whole, and so can be the integer that a contract asks for. */
export const isWholeText = (text: string): boolean => exactOf(text).exponent >= 0;

/** The order of two numbers by their texts, as BigDecimal.compareTo gives it: -1, 0 or 1. */
export const decimalOrderOf = (first: string, second: string): number => {
  const one = exactOf(first);
  const other = exactOf(second);
  const signOne = signOf(one);
  const signOther = signOf(other);
  if (signOne !== signOther || signOne === 0) {
    return Math.sign(signOne - signOther);
  }
  const order = sizeOrderOf(one, other);
  return one.isNegative ? -order : order;
};

const signOf = (exact: Exact): number => {
  if (exact.digits === "") {
    return 0;
  }
  return exact.isNegative ? -1 : 1;
};

/** The order of the sizes of two numbers that are not zero. */
const sizeOrderOf = (one: Exact, other: Exact): number => {
  const magnitudeOne = one.digits.length + one.exponent;
  const magnitudeOther = other.digits.length + other.exponent;
  if (magnitudeOne !== magnitudeOther) {
    return Math.sign(magnitudeOne - magnitudeOther);
  }
  const width = Math.max(one.digits.length, other.digits.length);
  const digitsOne = one.digits.padEnd(width, "0");
  const digitsOther = other.digits.padEnd(width, "0");
  if (digitsOne === digitsOther) {
    return 0;
  }
  return digitsOne < digitsOther ? -1 : 1;
};

/** The exact sum of numbers by their texts, written plain. */
export const sumTextOf = (texts: readonly string[]): string => {
  const parts = texts.map(exactOf);
  const exponent = Math.min(0, ...parts.map((part) => part.exponent));
  const total = parts.reduce((sum, { isNegative, digits, exponent: own }) => {
    const size = BigInt(digits === "" ? "0" : digits) * TEN ** BigInt(own - exponent);
    return isNegative ? sum - size : sum + size;
  }, 0n);
  return plainTextOf(`${total}e${exponent}`);
};

/** Whether a number is a whole multiple of a step, as BigDecimal's remainder answers it, with every digit. */
export const isMultipleText = (text: string, step: string): boolean => {
  const value = exactOf(text);
  const divisor = exactOf(step);
  if (divisor.digits === "" || value.digits === "") {
    return value.digits === "";
  }
  const shift = value.exponent - divisor.exponent;
  const dividend = BigInt(value.digits) * (shift > 0 ? TEN ** BigInt(shift) : 1n);
  const by = BigInt(divisor.digits) * (shift < 0 ? TEN ** BigInt(-shift) : 1n);
  return dividend % by === 0n;
};

const TEN = 10n;

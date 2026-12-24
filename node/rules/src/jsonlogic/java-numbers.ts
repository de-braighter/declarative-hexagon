/**
 * Java's own readings of numbers, which json-logic-java 1.1.0 applies: `Double.parseDouble`, `Double.toString`,
 * the cast of a double to an `int`, and `Integer.parseInt`. A deliberate copy of their behaviour, since the library
 * is the definition of JsonLogic here (JSONLOGIC.md §1).
 */

const INT_MAXIMUM = 2_147_483_647;
const INT_MINIMUM = -2_147_483_648;
const DECIMAL_DIGITS = 10;
/** Java writes a double without an exponent from 10^-3 up to below 10^7. */
const PLAIN_LOWEST = 1e-3;
const PLAIN_LIMIT = 1e7;
const HIGHEST_SPACE = 0x20;
// Each part of the pattern has one way to match a text, so a long text of digits is read in linear time.
const JAVA_NUMBER =
  /^[+-]?(?:NaN|Infinity|0[xX](?:[0-9a-fA-F]+\.?|[0-9a-fA-F]*\.[0-9a-fA-F]+)[pP][+-]?[0-9]+[fFdD]?|(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?[fFdD]?)$/;
const HEXADECIMAL = /^([+-]?)0[xX]([0-9a-fA-F]*)\.?([0-9a-fA-F]*)[pP]([+-]?[0-9]+)/;
const SUFFIX = /[fFdD]$/;

/** Java's `String.trim`: every code unit up to U+0020 at either end goes. */
export function javaTrimOf(text: string): string {
  let start = 0;
  let end = text.length;
  while (start < end && text.charCodeAt(start) <= HIGHEST_SPACE) {
    start += 1;
  }
  while (end > start && text.charCodeAt(end - 1) <= HIGHEST_SPACE) {
    end -= 1;
  }
  return text.slice(start, end);
}

/** Java's `Double.parseDouble`, or undefined where it throws `NumberFormatException`. */
export function javaDoubleOf(text: string): number | undefined {
  const trimmed = javaTrimOf(text);
  if (!JAVA_NUMBER.test(trimmed)) {
    return undefined;
  }
  const hexadecimal = HEXADECIMAL.exec(trimmed);
  if (hexadecimal !== null) {
    return hexadecimalDoubleOf(hexadecimal);
  }
  return Number(trimmed.replace(SUFFIX, ""));
}

const BITS_PER_DIGIT = 4;
const MANTISSA_BITS = 53;
const LOWEST_UNIT_EXPONENT = -1074;
const HIGHEST_EXPONENT = 1023;
/** Beyond this binary exponent a nonzero value is surely infinite or zero, so a longer exponent is not expanded. */
const EXPONENT_CLAMP = 1_000_000;

function hexadecimalDoubleOf(parts: RegExpExecArray): number {
  const [, sign = "", whole = "", fraction = "", exponent = "0"] = parts;
  const mantissa = BigInt(`0x0${whole}${fraction}`);
  const clamped = Math.max(-EXPONENT_CLAMP, Math.min(EXPONENT_CLAMP, Number(exponent)));
  const magnitude = doubleOfBinary(mantissa, clamped - BITS_PER_DIGIT * fraction.length);
  return sign === "-" ? -magnitude : magnitude;
}

/** The double nearest `mantissa · 2^exponent`, ties to even, as IEEE 754 rounds. */
export function doubleOfBinary(mantissa: bigint, exponent: number): number {
  if (mantissa === 0n) {
    return 0;
  }
  const length = mantissa.toString(2).length;
  if (exponent + length - 1 > HIGHEST_EXPONENT) {
    return Number.POSITIVE_INFINITY;
  }
  let unitExponent = Math.max(exponent + length - MANTISSA_BITS, LOWEST_UNIT_EXPONENT);
  let units = roundedShiftOf(mantissa, unitExponent - exponent);
  if (units === 1n << BigInt(MANTISSA_BITS)) {
    units >>= 1n;
    unitExponent += 1;
  }
  if (unitExponent + MANTISSA_BITS - 1 > HIGHEST_EXPONENT) {
    return Number.POSITIVE_INFINITY;
  }
  return scaledByPowerOfTwo(Number(units), unitExponent);
}

function roundedShiftOf(mantissa: bigint, shift: number): bigint {
  if (shift <= 0) {
    return mantissa << BigInt(-shift);
  }
  const bits = BigInt(shift);
  const quotient = mantissa >> bits;
  const remainder = mantissa - (quotient << bits);
  const half = 1n << (bits - 1n);
  const roundsUp = remainder > half || (remainder === half && (quotient & 1n) === 1n);
  return roundsUp ? quotient + 1n : quotient;
}

const HALF_RANGE = 600;

/** `value · 2^exponent` in two exact steps, so that no step leaves the range of a double. */
function scaledByPowerOfTwo(value: number, exponent: number): number {
  const first = Math.max(-HALF_RANGE, Math.min(HALF_RANGE, exponent));
  return value * 2 ** first * 2 ** (exponent - first);
}

/** Java's `(int)` cast of a double: toward zero, `NaN` as 0, and clamped to the range of an `int`. */
export function javaIntOf(value: number): number {
  if (Number.isNaN(value)) {
    return 0;
  }
  return Math.max(INT_MINIMUM, Math.min(INT_MAXIMUM, Math.trunc(value))) + 0;
}

/** Java's `Integer.parseInt` in base 10, or undefined where it throws. It reads every decimal digit of the BMP. */
export function javaIntegerOf(text: string): number | undefined {
  const isSigned = text.startsWith("-") || text.startsWith("+");
  const digits = isSigned ? text.slice(1) : text;
  if (digits.length === 0) {
    return undefined;
  }
  let magnitude = 0;
  for (let position = 0; position < digits.length; position += 1) {
    const digit = decimalDigitOf(digits.charCodeAt(position));
    if (digit === undefined) {
      return undefined;
    }
    magnitude = magnitude * DECIMAL_DIGITS + digit;
    if (magnitude > -INT_MINIMUM) {
      return undefined;
    }
  }
  const value = text.startsWith("-") ? -magnitude : magnitude;
  return value > INT_MAXIMUM ? undefined : value + 0;
}

const DIGIT = /^\p{Nd}$/u;
const FIRST_SURROGATE = 0xd800;
const LAST_SURROGATE = 0xdfff;

/** The value of a decimal digit of the BMP: Unicode places each script's digits as a run from its zero. */
function decimalDigitOf(unit: number): number | undefined {
  const isSurrogate = unit >= FIRST_SURROGATE && unit <= LAST_SURROGATE;
  if (isSurrogate || !DIGIT.test(String.fromCharCode(unit))) {
    return undefined;
  }
  let offset = 0;
  while (DIGIT.test(String.fromCharCode(unit - offset - 1))) {
    offset += 1;
  }
  return offset % DECIMAL_DIGITS;
}

export { INT_MAXIMUM, PLAIN_LIMIT, PLAIN_LOWEST };

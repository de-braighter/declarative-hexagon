/**
 * The boundary that numbers cross into and out of JsonLogic, as Java's `JsonLogicProvider.safeNumber` draws it:
 * a decimal must be the one that Java writes for its nearest double, and an integer at most 2^53 - 1 in magnitude.
 */
import { javaDoubleTextOf } from "./java-values.ts";

const INT_LIMIT = 2n ** 31n;
const TEN = 10n;
const SAFE_DIGITS = 16;
const MAX_SAFE = BigInt(Number.MAX_SAFE_INTEGER);
const JAVA_TEXT = /^-?(\d*)\.?(\d*)(?:E(-?\d+))?$/;

/** A decimal as `units · 10^exponent`, with neither leading nor trailing zeros in `units`; zero has no units. */
interface Decimal {
  readonly units: string;
  readonly exponent: bigint;
}

/** Counted by a loop: the pattern `0+$` takes quadratic time on a text of many runs of zeros. */
function trailingZerosOf(digits: string): number {
  let end = digits.length;
  while (end > 0 && digits[end - 1] === "0") {
    end -= 1;
  }
  return digits.length - end;
}

function decimalOf(digits: string, exponent: bigint): Decimal {
  const units = digits.replace(/^0+/, "");
  const trailing = trailingZerosOf(units);
  return units.length === 0
    ? { units: "", exponent: 0n }
    : { units: units.slice(0, units.length - trailing), exponent: exponent + BigInt(trailing) };
}

function javaDecimalOf(value: number): Decimal {
  const parts = JAVA_TEXT.exec(javaDoubleTextOf(value));
  const whole = parts?.[1] ?? "";
  const fraction = parts?.[2] ?? "";
  return decimalOf(whole + fraction, BigInt(parts?.[3] ?? "0") - BigInt(fraction.length));
}

const isZero = (decimal: Decimal): boolean => decimal.units.length === 0;

function isUnsafeInteger(decimal: Decimal): boolean {
  if (isZero(decimal) || decimal.exponent < 0n) {
    return false;
  }
  if (BigInt(decimal.units.length) + decimal.exponent > BigInt(SAFE_DIGITS)) {
    return true;
  }
  return BigInt(decimal.units) * TEN ** decimal.exponent > MAX_SAFE;
}

/** Whether a decimal, of its sign aside, crosses the boundary as the double `value` that it reads to. */
function crosses(decimal: Decimal, value: number): boolean {
  if (!Number.isFinite(value)) {
    return false;
  }
  const java = javaDecimalOf(value);
  const isSame = java.units === decimal.units && (isZero(java) || java.exponent === decimal.exponent);
  return isSame && !isUnsafeInteger(decimal);
}

/**
 * Whether a number of a document crosses the boundary: its scale must also fit Java's `BigDecimal`, an `int`.
 * The parts are those of JSON's grammar, the sign aside.
 */
export function isSafeLiteral(whole: string, fraction: string, exponent: string): boolean {
  const scale = BigInt(fraction.length) - BigInt(exponent);
  if (scale < -INT_LIMIT || scale >= INT_LIMIT) {
    return false;
  }
  const decimal = decimalOf(whole + fraction, BigInt(exponent) - BigInt(fraction.length));
  return crosses(decimal, Number(`${whole}.${fraction || "0"}e${exponent}`));
}

const TWO = 2n;
const FIVE = 5n;

/** The terminating decimal of an exact fraction in lowest terms, or undefined when it does not terminate. */
function terminatingOf(numerator: bigint, denominator: bigint): Decimal | undefined {
  let rest = denominator;
  let places = 0n;
  let scaled = numerator < 0n ? -numerator : numerator;
  while (rest % TWO === 0n || rest % FIVE === 0n) {
    const factor = rest % TWO === 0n ? TWO : FIVE;
    rest /= factor;
    scaled *= TEN / factor;
    places += 1n;
  }
  return rest === 1n ? decimalOf(scaled.toString(), -places) : undefined;
}

/** The double of an exact fact, or undefined where Java's provider refuses it at the boundary. */
export function doubleOfFact(numerator: bigint, denominator: bigint): number | undefined {
  const decimal = terminatingOf(numerator, denominator);
  if (decimal === undefined) {
    return undefined;
  }
  const magnitude = Number(`${decimal.units || "0"}e${decimal.exponent}`);
  const value = numerator < 0n ? -magnitude : magnitude;
  return crosses(decimal, value) ? value : undefined;
}

/** Whether a result of the library crosses the boundary: finite, and an integer no larger than 2^53 - 1. */
export const isSafeResult = (value: number): boolean =>
  Number.isFinite(value) && !(Number.isInteger(value) && Math.abs(value) > Number.MAX_SAFE_INTEGER);

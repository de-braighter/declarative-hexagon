import { require } from "./invalid.ts";

/** The most repetitions of a power and of a fold over a count, and the most decimal places of a rounding. */
export const MAX_REPETITIONS = 600;
export const MAX_DECIMAL_PLACES = 18;
/** The most digits before or after the point of a number, so that a fact such as 1E+999999999 is refused. */
export const MAX_DIGITS = 1000;
/** The most digits of the numerator and of the denominator of any number that an operation yields (BOUNDS.md, W1). */
export const MAX_NUMBER_DIGITS = 10_000;

/** The two roundings the language offers. */
export const RoundingMode = { halfUp: "HALF_UP", halfEven: "HALF_EVEN" } as const;
export type RoundingMode = (typeof RoundingMode)[keyof typeof RoundingMode];

const DECIMAL = /^([+-]?)(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/;
const TEN = 10n;
const NUMBER_LIMIT = TEN ** BigInt(MAX_NUMBER_DIGITS);
const BEYOND_DIGITS = `number beyond ${MAX_NUMBER_DIGITS} digits`;

const absoluteOf = (value: bigint): bigint => (value < 0n ? -value : value);

function greatestDivisorOf(left: bigint, right: bigint): bigint {
  let first = absoluteOf(left);
  let second = absoluteOf(right);
  while (second !== 0n) {
    [first, second] = [second, first % second];
  }
  return first;
}

/** A reduced exact rational number, also one without a terminating decimal expansion. */
export class Rational {
  readonly numerator: bigint;
  readonly denominator: bigint;

  constructor(numerator: bigint, denominator: bigint) {
    require(denominator !== 0n, "division by zero");
    const sign = denominator < 0n ? -1n : 1n;
    const divisor = greatestDivisorOf(numerator, denominator);
    const common = divisor === 0n ? 1n : divisor;
    this.numerator = (sign * numerator) / common;
    this.denominator = (sign * denominator) / common;
    // A comparison with 10^10000 counts the digits without writing the number out.
    require(absoluteOf(this.numerator) < NUMBER_LIMIT && this.denominator < NUMBER_LIMIT, BEYOND_DIGITS);
  }

  /** Reads a decimal text such as `-12.5` or `25E-2` exactly, as Java's BigDecimal does. */
  static parse(text: string): Rational {
    const parts = DECIMAL.exec(text);
    const whole = parts?.[2] ?? "";
    const fraction = parts?.[3] ?? "";
    require(parts !== null && whole.length + fraction.length > 0, `invalid number ${text}`);
    const sign = parts[1] === "-" ? -1n : 1n;
    const scale = fraction.length - Number(parts[4] ?? "0");
    const precision = (whole + fraction).replace(/^0+(?=.)/, "").length;
    if (/^0*$/.test(whole + fraction)) {
      // A zero is exempt from the bound, so it must never expand its exponent (finding F2).
      return new Rational(0n, 1n);
    }
    require(scale <= MAX_DIGITS && precision - scale <= MAX_DIGITS, `number beyond ${MAX_DIGITS} digits`);
    const units = sign * BigInt(whole + fraction);
    return scale >= 0
      ? new Rational(units, TEN ** BigInt(scale))
      : new Rational(units * TEN ** BigInt(-scale), 1n);
  }

  static of(integer: number): Rational {
    return new Rational(BigInt(integer), 1n);
  }

  isInteger(): boolean {
    return this.denominator === 1n;
  }

  compare(other: Rational): number {
    const difference = this.numerator * other.denominator - other.numerator * this.denominator;
    return Number(difference > 0n) - Number(difference < 0n);
  }

  equals(other: Rational): boolean {
    return this.numerator === other.numerator && this.denominator === other.denominator;
  }

  add(other: Rational): Rational {
    return new Rational(
      this.numerator * other.denominator + other.numerator * this.denominator,
      this.denominator * other.denominator,
    );
  }

  negate(): Rational {
    return new Rational(-this.numerator, this.denominator);
  }

  multiply(other: Rational): Rational {
    return new Rational(this.numerator * other.numerator, this.denominator * other.denominator);
  }

  divide(other: Rational): Rational {
    return new Rational(this.numerator * other.denominator, this.denominator * other.numerator);
  }

  power(exponent: Rational): Rational {
    const count = boundedIntegerOf(exponent, -MAX_REPETITIONS, MAX_REPETITIONS, "invalid power");
    require(this.numerator !== 0n || count > 0, "undefined power");
    const times = BigInt(Math.abs(count));
    // A power that must pass the bound is refused before it is computed: a base of d digits is at least 10^(d-1).
    const isSurelyBeyond = (part: bigint): boolean =>
      (absoluteOf(part).toString().length - 1) * Math.abs(count) >= MAX_NUMBER_DIGITS;
    require(!isSurelyBeyond(this.numerator) && !isSurelyBeyond(this.denominator), BEYOND_DIGITS);
    return count >= 0
      ? new Rational(this.numerator ** times, this.denominator ** times)
      : new Rational(this.denominator ** times, this.numerator ** times);
  }

  round(places: number, mode: RoundingMode): Rational {
    require(places >= 0 && places <= MAX_DECIMAL_PLACES, "invalid decimal places");
    const scale = TEN ** BigInt(places);
    const scaled = absoluteOf(this.numerator) * scale;
    const remainder = scaled % this.denominator;
    const tie = remainder * 2n - this.denominator;
    let units = scaled / this.denominator;
    if (tie > 0n || (tie === 0n && (mode === RoundingMode.halfUp || units % 2n === 1n))) {
      units += 1n;
    }
    return new Rational(this.numerator < 0n ? -units : units, scale);
  }

  toString(): string {
    return this.isInteger() ? `${this.numerator}` : `${this.numerator}/${this.denominator}`;
  }
}

/** The integer that a rational holds, refused unless it is integral and lies within the bounds. */
export function boundedIntegerOf(value: Rational, lowest: number, highest: number, message: string): number {
  require(value.isInteger() &&
    value.numerator >= BigInt(lowest) &&
    value.numerator <= BigInt(highest), message);
  return Number(value.numerator);
}

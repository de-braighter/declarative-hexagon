// A number as the decimal digits that a person reads, so that no binary fraction decides how it
// is rounded and no runtime writes it in its own way.

/** The digits before and after the decimal point; `whole` holds one digit at least. */
export type Decimal = { negative: boolean; whole: string; fraction: string };

const HALF = "5";

/**
 * The shortest digits that name the number, moved by `shift` places, as a percentage is by two.
 * JavaScript and Java agree on these digits, which is why both start from them.
 */
function shortestDecimalOf(value: number, shift: number): Decimal {
  const [mantissa = "0", exponent = "0"] = Math.abs(value).toExponential().split("e");
  const digits = mantissa.replace(".", "");
  const point = (value === 0 ? 0 : Number(exponent) + shift) + 1;
  const negative = value < 0;
  if (point <= 0) {
    return { negative, whole: "0", fraction: "0".repeat(-point) + digits };
  }
  return { negative, whole: digits.slice(0, point).padEnd(point, "0"), fraction: digits.slice(point) };
}

/** Rounds half away from zero. The digits are rounded as one whole number. */
function roundedTo(decimal: Decimal, most: number): Decimal {
  if (decimal.fraction.length <= most) {
    return decimal;
  }
  const carry = decimal.fraction.charAt(most) >= HALF ? 1n : 0n;
  const kept = (BigInt(decimal.whole + decimal.fraction.slice(0, most)) + carry)
    .toString()
    .padStart(most + 1, "0");
  const point = kept.length - most;
  return { negative: decimal.negative, whole: kept.slice(0, point), fraction: kept.slice(point) };
}

/** `least` and `most` are the fewest and the most digits after the decimal point. */
export type Digits = { least: number; most: number; shift?: number };

/**
 * The digits of a number as a text shows them: rounded to `most` digits after the point, without
 * zeros at the end beyond `least`.
 */
export function decimalOf(value: number, { least, most, shift = 0 }: Digits): Decimal {
  const rounded = roundedTo(shortestDecimalOf(value, shift), most);
  const fraction = rounded.fraction.replace(/0+$/, "").padEnd(least, "0");
  return { ...rounded, fraction };
}

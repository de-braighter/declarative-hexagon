// Rounds a number on its decimal digits, as a person reads it.

const HALF = "5";

/**
 * The digits of a number, rounded as one whole number, so that no binary fraction decides a half.
 */
function roundedDigits(whole: string, fraction: string, digits: number): string {
  const carry = fraction.charAt(digits) >= HALF ? 1n : 0n;
  const kept = (BigInt(whole + fraction.slice(0, digits)) + carry).toString();
  // At least one digit must stand before the decimal point.
  return kept.padStart(digits + 1, "0");
}

/**
 * Rounds half away from zero on the number's shortest decimal form, as the shown text and Excel's
 * ROUND do: 1.005 becomes 1.01, although its binary value lies just below.
 */
export function rounded(value: number, digits: number): number {
  if (!Number.isFinite(value)) {
    return value;
  }
  const shortest = String(Math.abs(value));
  // A number that prints with an exponent is below any decimal that is kept, or too large to hold
  // one.
  if (shortest.includes("e")) {
    return Math.abs(value) < 1 ? 0 : value;
  }
  const [whole = "0", fraction = ""] = shortest.split(".");
  if (fraction.length <= digits) {
    return value === 0 ? 0 : value;
  }
  const kept = roundedDigits(whole, fraction, digits);
  const point = kept.length - digits;
  const answer = Math.sign(value) * Number(`${kept.slice(0, point)}.${kept.slice(point)}`);
  // Never -0, which would show as -0.00.
  return answer === 0 ? 0 : answer;
}

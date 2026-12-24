/**
 * The texts the Java build gives a decimal. A weave file and an OpenAPI contract hold it as a BigDecimal, an
 * AsyncAPI contract as a double, and each prints it in its own way: 1e3 is 1E+3 as a BigDecimal, 1000.0 as a double.
 */
const LITERAL = /^([-+]?)([0-9]*)(?:\.([0-9]*))?(?:[eE]([-+]?[0-9]+))?$/;
/** BigDecimal writes a number without an exponent while its adjusted exponent is no less than this. */
const LEAST_PLAIN_EXPONENT = -6;
/** Double.toString writes a number without an exponent from this size on, up to the next. */
const LEAST_PLAIN_DOUBLE = 1e-3;
const MOST_PLAIN_DOUBLE = 1e7;

/**
 * As Jackson's text of a decimal it reads as BigDecimal: its node factory strips the trailing zeros, so 1.0 is 1,
 * 2.50 is 2.5 and 100.0 is 1E+2, and every zero is 0. The literal has no underscores.
 */
export const bigDecimalTextOf = (literal: string): string => {
  const [, sign = "", whole = "", fraction = "", exponent = "0"] = LITERAL.exec(literal) ?? [];
  const digits = `${whole}${fraction}`.replace(/^0+/, "");
  if (digits === "") {
    return "0";
  }
  const unscaled = digits.replace(/0+$/, "");
  const scale = fraction.length - Number(exponent) - (digits.length - unscaled.length);
  const adjusted = unscaled.length - 1 - scale;
  const minus = sign === "-" ? "-" : "";
  if (scale >= 0 && adjusted >= LEAST_PLAIN_EXPONENT) {
    return minus + plainOf(unscaled, scale);
  }
  const rest = unscaled.length > 1 ? `.${unscaled.slice(1)}` : "";
  return `${minus}${unscaled[0]}${rest}E${adjusted < 0 ? "" : "+"}${adjusted}`;
};

const plainOf = (unscaled: string, scale: number): string => {
  if (scale === 0) {
    return unscaled;
  }
  const digits = unscaled.padStart(scale + 1, "0");
  return `${digits.slice(0, digits.length - scale)}.${digits.slice(digits.length - scale)}`;
};

/** As Java's Double.toString: the shortest digits, plain between 10^-3 and 10^7, else with an exponent. */
export const doubleTextOf = (number: number): string => {
  if (!Number.isFinite(number)) {
    return Number.isNaN(number) ? "NaN" : `${number < 0 ? "-" : ""}Infinity`;
  }
  const size = Math.abs(number);
  if (size === 0 || (size >= LEAST_PLAIN_DOUBLE && size < MOST_PLAIN_DOUBLE)) {
    const text = Object.is(number, -0) ? "-0" : String(number);
    return text.includes(".") ? text : `${text}.0`;
  }
  const [mantissa = "", exponent = "0"] = number.toExponential().split("e");
  const digits = mantissa.includes(".") ? mantissa : `${mantissa}.0`;
  return `${digits}E${Number(exponent)}`;
};

// How a text of a document enters a page and its sheet, so that no value can end its place and add
// markup or a rule of its own.

const MARKUP_SIGNS: Readonly<Record<string, string>> = {
  "&": "&amp;",
  "<": "&lt;",
  ">": "&gt;",
  '"': "&quot;",
  "'": "&#39;",
};
const MARKUP_SIGN = /[&<>"']/g;

/** A text as the content of an element or the value of an attribute in double quotes. */
export const markupTextOf = (text: string): string =>
  text.replace(MARKUP_SIGN, (sign) => MARKUP_SIGNS[sign] ?? sign);

const HEXADECIMAL = 16;
/** Letters and digits of ASCII, the space, the hyphen and the underscore need no escape in a sheet. */
const PLAIN_IN_SHEET = /^[A-Za-z0-9 _-]$/;

const sheetSignOf = (sign: string): string =>
  PLAIN_IN_SHEET.test(sign) ? sign : `\\${(sign.codePointAt(0) ?? 0).toString(HEXADECIMAL)} `;

/**
 * A text as a sheet quotes it. Every other sign is written by its number, so neither a quote nor
 * the end of the sheet's element can stand in it.
 */
export const sheetTextOf = (text: string): string => `"${Array.from(text, sheetSignOf).join("")}"`;

const HUNDREDTHS = 100;

/**
 * A length as a sheet computes it from a whole number of hundredths, such as `calc(1050pt/100)`.
 * A whole number is written alike by every runtime; a fraction is not.
 */
export function lengthOf(amount: number, unit: string, what: string): string {
  if (!Number.isFinite(amount) || amount < 0) {
    throw new Error(`${what} must be a number that is not below 0`);
  }
  return `calc(${Math.round(amount * HUNDREDTHS)}${unit}/${HUNDREDTHS})`;
}

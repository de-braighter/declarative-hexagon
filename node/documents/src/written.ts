// A number and a day as the text of a locale, written from the table of the forms alone.
import { type Digits, decimalOf } from "./decimal.ts";
import type { LocaleForm } from "./locale-forms.ts";

/** The signs of a number; a theme may name its own in place of those of the locale. */
export type Signs = { group?: string | undefined; decimal?: string | undefined };

const PERCENT_SHIFT = 2;
const DAY_DIGITS = 2;

/** The Latin digits of a text as the digits of the form. A digit may take two code units. */
function localDigitsOf(text: string, form: LocaleForm): string {
  const digits = [...form.digits];
  return text.replace(/\d/g, (digit) => digits[Number(digit)] ?? digit);
}

/** The digits before the decimal point in groups, from the right: one of `first`, then of `next`. */
function groupsOf(whole: string, form: LocaleForm): string[] {
  if (whole.length < form.first + form.least) {
    return [whole];
  }
  const groups = [whole.slice(-form.first)];
  let rest = whole.slice(0, -form.first);
  while (rest.length > form.next) {
    groups.unshift(rest.slice(-form.next));
    rest = rest.slice(0, -form.next);
  }
  return [rest, ...groups];
}

function writtenDecimal(value: number, digits: Digits, form: LocaleForm, signs: Signs): string {
  const { whole, fraction } = decimalOf(value, digits);
  const grouped = groupsOf(whole, form)
    .map((group) => localDigitsOf(group, form))
    .join(signs.group ?? form.group);
  return fraction === ""
    ? grouped
    : grouped + (signs.decimal ?? form.decimal) + localDigitsOf(fraction, form);
}

/** A number below zero keeps its sign also where it rounds to zero, as a spreadsheet shows it. */
const signOf = (value: number, form: LocaleForm): string => (value < 0 ? form.minus : "");

export const writtenNumber = (value: number, digits: Digits, form: LocaleForm, signs: Signs = {}): string =>
  signOf(value, form) + writtenDecimal(value, digits, form, signs);

/** A share as a percentage: 0.125 is written as 12.5 with the sign of the locale. */
export function writtenPercent(share: number, most: number, form: LocaleForm, signs: Signs = {}): string {
  const digits = { least: 0, most, shift: PERCENT_SHIFT };
  return signOf(share, form) + form.percent + writtenDecimal(share, digits, form, signs) + form.percentEnd;
}

/** The day in the calendar of ISO 8601, whatever calendar the locale counts in. */
export function writtenDay(day: Date, form: LocaleForm): string {
  const padded = (part: number): string => String(part).padStart(DAY_DIGITS, "0");
  const text = form.day
    .replace("{d}", padded(day.getUTCDate()))
    .replace("{m}", padded(day.getUTCMonth() + 1))
    .replace("{y}", String(day.getUTCFullYear()));
  return localDigitsOf(text, form);
}

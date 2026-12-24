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

/** The sizes of the groups of a number, which a percentage may have of its own. */
type Sizes = { first: number; next: number; least: number };
const sizesOfNumber = (form: LocaleForm): Sizes => form;
const sizesOfPercent = (form: LocaleForm): Sizes => ({
  first: form.percentFirst,
  next: form.percentNext,
  least: form.percentLeast,
});

/** The digits before the decimal point in groups, from the right: one of `first`, then of `next`. */
function groupsOf(whole: string, { first, next, least }: Sizes): string[] {
  if (whole.length < first + least) {
    return [whole];
  }
  const groups = [whole.slice(-first)];
  let rest = whole.slice(0, -first);
  while (rest.length > next) {
    groups.unshift(rest.slice(-next));
    rest = rest.slice(0, -next);
  }
  return [rest, ...groups];
}

type Writing = { digits: Digits; sizes: Sizes; form: LocaleForm; signs: Signs };

function writtenDecimal(value: number, { digits, sizes, form, signs }: Writing): string {
  const { whole, fraction } = decimalOf(value, digits);
  const grouped = groupsOf(whole, sizes)
    .map((group) => localDigitsOf(group, form))
    .join(signs.group ?? form.group);
  return fraction === ""
    ? grouped
    : grouped + (signs.decimal ?? form.decimal) + localDigitsOf(fraction, form);
}

/** A number below zero keeps its sign also where it rounds to zero, as a spreadsheet shows it. */
const signOf = (value: number, form: LocaleForm): string => (value < 0 ? form.minus : "");

export const writtenNumber = (value: number, digits: Digits, form: LocaleForm, signs: Signs = {}): string =>
  signOf(value, form) + writtenDecimal(value, { digits, sizes: sizesOfNumber(form), form, signs });

/** A share as a percentage: 0.125 is written as 12.5 with the sign of the locale. */
export function writtenPercent(share: number, most: number, form: LocaleForm, signs: Signs = {}): string {
  const digits = { least: 0, most, shift: PERCENT_SHIFT };
  const written = writtenDecimal(share, { digits, sizes: sizesOfPercent(form), form, signs });
  return signOf(share, form) + form.percent + written + form.percentEnd;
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

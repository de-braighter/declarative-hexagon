// Reads the form of a locale from the locale data of the Node.js that runs this file. It serves
// `npm run locales` alone: no build and no test of a document reads the data of a runtime.
import type { LocaleForm } from "../src/locale-forms.ts";

const NUMBER_PARTS = ["integer", "group", "decimal", "fraction"];
const TWO_DECIMALS = { minimumFractionDigits: 2, maximumFractionDigits: 2 };
const PERCENT = { style: "percent", maximumFractionDigits: 1 } as const;
/** ISO 8601 counts in this calendar, and so does every day of a document. */
export const DAY_OPTIONS = {
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
  timeZone: "UTC",
  calendar: "gregory",
} as const;
const A_DAY = new Date(Date.UTC(2026, 2, 5));
const DAY_MARKS: Readonly<Record<string, string>> = { day: "{d}", month: "{m}", year: "{y}" };
const MOST_UNGROUPED_DIGITS = 9;
const LARGE = 1234567.891;
const NARROW_SPACE = "\u202f";
const PERCENT_SCALE = 100;

type Parts = Intl.NumberFormatPart[];

const partsOf = (locale: string, value: number, options: Intl.NumberFormatOptions = TWO_DECIMALS): Parts =>
  new Intl.NumberFormat(locale, options).formatToParts(value);
const signOf = (parts: Parts, type: string): string => parts.find((part) => part.type === type)?.value ?? "";
const textOf = (parts: Parts): string => parts.map((part) => part.value).join("");

/** What stands before the digits of a number and what stands behind them. */
function affixesOf(parts: Parts): { start: string; end: string } {
  const isDigits = (part: Intl.NumberFormatPart): boolean => NUMBER_PARTS.includes(part.type);
  const first = parts.findIndex(isDigits);
  const last = parts.findLastIndex(isDigits);
  return { start: textOf(parts.slice(0, first)), end: textOf(parts.slice(last + 1)) };
}

/** The fewest digits before the first group of a number that is grouped. */
function leastOf(locale: string, first: number, options: Intl.NumberFormatOptions, shift: number): number {
  for (let least = 1; least <= MOST_UNGROUPED_DIGITS; least += 1) {
    const value = Number("1".repeat(first + least)) / shift;
    if (partsOf(locale, value, options).some((part) => part.type === "group")) {
      return least;
    }
  }
  throw new Error(`${locale} groups no number`);
}

/** The sizes of the groups of a large number: the one before the decimal point, and those before it. */
function groupsOf(locale: string, value: number, options: Intl.NumberFormatOptions, shift: number) {
  const parts = partsOf(locale, value, options);
  const sizes = parts.filter((part) => part.type === "integer").map((part) => [...part.value].length);
  const first = sizes.at(-1) ?? 0;
  return { parts, first, next: sizes.at(-2) ?? first, least: leastOf(locale, first, options, shift) };
}

function dayOf(locale: string): string {
  const parts = new Intl.DateTimeFormat(locale, DAY_OPTIONS).formatToParts(A_DAY);
  const markOf = (part: Intl.DateTimeFormatPart): string => {
    if (part.type !== "literal" && DAY_MARKS[part.type] === undefined) {
      throw new Error(`${locale} writes a day with ${part.type}`);
    }
    // `format` of JavaScript writes a plain space where the data names a narrow one, and a
    // document does as `format` does.
    return DAY_MARKS[part.type] ?? part.value.replaceAll(NARROW_SPACE, " ");
  };
  return parts.map(markOf).join("");
}

/** The form that the locale data of this Node.js gives a locale. */
export function probedFormOf(locale: string): LocaleForm {
  const plain = new Intl.NumberFormat(locale, { useGrouping: false }).format(1234567890);
  const large = groupsOf(locale, LARGE, TWO_DECIMALS, 1);
  const share = groupsOf(locale, LARGE, PERCENT, PERCENT_SCALE);
  const percent = affixesOf(partsOf(locale, 0.125, PERCENT));
  return {
    digits: [...plain].at(-1) + [...plain].slice(0, -1).join(""),
    group: signOf(large.parts, "group"),
    decimal: signOf(large.parts, "decimal"),
    first: large.first,
    next: large.next,
    least: large.least,
    minus: affixesOf(partsOf(locale, -1.5)).start,
    percent: percent.start,
    percentEnd: percent.end,
    percentFirst: share.first,
    percentNext: share.next,
    percentLeast: share.least,
    day: dayOf(locale),
  };
}

/** The texts that the locale data of this Node.js writes, to compare the table with. */
export const probedTexts = {
  number: (locale: string, value: number): string => textOf(partsOf(locale, value)),
  whole: (locale: string, value: number): string =>
    textOf(partsOf(locale, value, { maximumFractionDigits: 0 })),
  percent: (locale: string, value: number): string => textOf(partsOf(locale, value, PERCENT)),
  day: (locale: string, day: Date): string => new Intl.DateTimeFormat(locale, DAY_OPTIONS).format(day),
};

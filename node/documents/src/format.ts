// Turns a value into a cell of the model, and a cell into the text that a page shows.
import { Format, type Cell, type Theme, type Value } from "./model.ts";
import { rounded } from "./rounding.ts";

export { rounded } from "./rounding.ts";

/**
 * The decimals of an amount of money. A cell of money holds its rounded value, so a total adds what
 * the lines show.
 */
export const MONEY_DIGITS = 2;
const TRUE_MARK = "✓";
const FALSE_MARK = "–";
const ISO_DAY_LENGTH = "2026-12-21".length;
const DAY = /^(\d{4})-(\d\d)-(\d\d)(?:T.*)?$/;
const PLAIN_DAY = /^\d{4}-\d\d-\d\d$/;
const NUMBER_FORMATS: readonly Format[] = [Format.number, Format.int, Format.money, Format.percent];
const DAY_OPTIONS: Intl.DateTimeFormatOptions = {
  day: "2-digit",
  month: "2-digit",
  year: "numeric",
  timeZone: "UTC",
};
const TWO_DECIMALS: Intl.NumberFormatOptions = {
  minimumFractionDigits: MONEY_DIGITS,
  maximumFractionDigits: MONEY_DIGITS,
};
const OPTIONS_BY_FORMAT: Partial<Record<Format, Intl.NumberFormatOptions>> = {
  [Format.int]: { maximumFractionDigits: 0 },
  [Format.percent]: { style: "percent", maximumFractionDigits: 1 },
};

/**
 * The day as the text writes it. A time after it is left out, so no time zone moves the day.
 * A day that no calendar holds, such as 30 February, is refused.
 */
function dayOf(text: string): Date {
  const [, year, month, day] = DAY.exec(text) ?? [];
  const moment = new Date(Date.UTC(Number(year), Number(month) - 1, Number(day)));
  const written = `${year}-${month}-${day}`;
  if (year === undefined || moment.toISOString().slice(0, ISO_DAY_LENGTH) !== written) {
    throw new Error(`"${text}" is not a date`);
  }
  return moment;
}

const isDayText = (value: unknown, format?: Format): value is string =>
  typeof value === "string" &&
  (format === Format.date || (format === undefined && PLAIN_DAY.test(value)));

const needsANumber = (format?: Format): format is Format =>
  format !== undefined && NUMBER_FORMATS.includes(format);

/** Refuses a value that no cell can show, or that its format cannot show. */
function assertShowable(value: unknown, format?: Format): asserts value is Exclude<Value, Date> {
  if (format === Format.date && value !== undefined) {
    throw new Error(`format "date" needs a day as YYYY-MM-DD, not ${JSON.stringify(value)}`);
  }
  if (typeof value === "number" && !Number.isFinite(value)) {
    throw new Error(`${String(value)} is not a number that can be shown`);
  }
  if (value !== undefined && typeof value === "object") {
    throw new Error("an object or a list cannot be shown as a value");
  }
  if (needsANumber(format) && value !== undefined && typeof value !== "number") {
    throw new Error(`format "${format}" needs a number, not "${String(value)}"`);
  }
}

function formatOfPlain(value: Exclude<Value, Date>): Format {
  if (typeof value !== "number") {
    return Format.text;
  }
  return Number.isInteger(value) ? Format.int : Format.number;
}

/**
 * The cell of a value. Without a format, the value decides: a day, a whole number, a number or a
 * text.
 */
export function cellOf(value: unknown, format?: Format): Cell {
  if (isDayText(value, format)) {
    return { value: dayOf(value), format: Format.date };
  }
  if (value instanceof Date) {
    return { value, format: Format.date };
  }
  assertShowable(value, format);
  // A zero has no sign to show.
  if (Object.is(value, -0)) {
    return cellOf(0, format);
  }
  if (format === Format.money && typeof value === "number") {
    return { value: rounded(value, MONEY_DIGITS), format };
  }
  return { value, format: format ?? formatOfPlain(value) };
}

/**
 * The signs that the theme names replace those of the locale, so the text does not follow the
 * runtime's locale data.
 */
function writtenNumber(value: number, options: Intl.NumberFormatOptions, theme: Theme): string {
  const signOf = (part: Intl.NumberFormatPart): string => {
    if (part.type === "group") {
      return theme.group ?? part.value;
    }
    return part.type === "decimal" ? (theme.decimal ?? part.value) : part.value;
  };
  return new Intl.NumberFormat(theme.locale, options).formatToParts(value).map(signOf).join("");
}

/** The text that Word and PDF show for a cell. */
export function shownTextOf({ value, format }: Cell, theme: Theme): string {
  if (value === undefined) {
    return "";
  }
  if (typeof value === "boolean") {
    return value ? TRUE_MARK : FALSE_MARK;
  }
  if (value instanceof Date) {
    return value.toLocaleDateString(theme.locale, DAY_OPTIONS);
  }
  if (typeof value === "string" || format === Format.text) {
    return String(value);
  }
  const written = writtenNumber(value, OPTIONS_BY_FORMAT[format] ?? TWO_DECIMALS, theme);
  return format === Format.money ? `${theme.currency} ${written}` : written;
}

export const isNumeric = (cell: Cell): boolean =>
  typeof cell.value === "number" && cell.format !== Format.text;

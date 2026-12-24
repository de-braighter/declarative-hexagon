import { isDayOfCalendar } from "./calendar.ts";

/**
 * A date as Java's `LocalDate.parse` reads it: four digits of the year, or a `+` and five to ten, as its
 * `EXCEEDS_PAD` asks, then two digits of the month and two of the day. A year with a `-` is below 0.
 */
const FULL_DATE = /^(?:([0-9]{4})|\+([0-9]{5,10}))-([0-9]{2})-([0-9]{2})$/;
const LAST_YEAR = 9999;

/** Whether a text is a date of the calendar in the form of RFC 3339, with a year from 0 to 9999, as networknt asks. */
export const isFullDate = (text: string): boolean => {
  const [, shortYear, longYear, month, day] = FULL_DATE.exec(text) ?? [];
  const year = Number(shortYear ?? longYear);
  return month !== undefined && year <= LAST_YEAR && isDayOfCalendar(year, Number(month), Number(day));
};

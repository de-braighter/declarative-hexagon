import { isDayOfCalendar } from "./calendar.ts";

/** A date as RFC 3339 writes it, full-date: four digits of the year, two of the month and two of the day. */
const FULL_DATE = /^([0-9]{4})-([0-9]{2})-([0-9]{2})$/;

/** Whether a text is a date of the calendar in the form of RFC 3339, as the format date asks. */
export const isFullDate = (text: string): boolean => {
  const [, year, month, day] = FULL_DATE.exec(text) ?? [];
  return year !== undefined && isDayOfCalendar(Number(year), Number(month), Number(day));
};

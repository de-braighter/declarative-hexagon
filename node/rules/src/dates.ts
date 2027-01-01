import { require } from "./invalid.ts";

/** A date with a year of four digits. The form `date` of a contract lets no later year pass. */
const DATE = /^[0-9]{4}-[0-9]{2}-[0-9]{2}$/;
const DATE_LENGTH = "0000-00-00".length;
const MILLISECONDS_PER_DAY = 86_400_000;

/** More days than lie between the first and the last date, so that a larger number is refused at once. */
export const MAX_DAYS = 4_000_000;

const dateAt = (day: number): string =>
  new Date(day * MILLISECONDS_PER_DAY).toISOString().slice(0, DATE_LENGTH);

/** The days from 1 January 1970 to a date. JavaScript reads 30 February as 2 March, so the text is compared. */
function dayOf(text: string): number {
  const day = DATE.test(text) ? Date.parse(`${text}T00:00:00Z`) / MILLISECONDS_PER_DAY : Number.NaN;
  require(!Number.isNaN(day) && dateAt(day) === text, "expected a date");
  return day;
}

/** Refuses a text that is no date, where a contract stores one. */
export function requireDate(text: string): void {
  dayOf(text);
}

export const daysBetween = (from: string, to: string): number => dayOf(to) - dayOf(from);

export function plusDays(date: string, days: number): string {
  const later = dateAt(dayOf(date) + days);
  require(DATE.test(later), "date beyond the years 0 to 9999");
  return later;
}

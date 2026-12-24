import { isDigitAt, numberAt } from "./digits.ts";
import type { FormatTest } from "./patterns.ts";

/** What Java's formatter of a time reads from the start of a text; it may leave signs after it unread. */
interface ReadTime {
  readonly hour: number;
  readonly minute: number;
  readonly second: number | undefined;
  readonly offsetMinutes: number;
}

const PAIR = 2;
const MOST_FRACTION_DIGITS = 9;
const MOST_OFFSET_HOURS = 23;
const MOST_OFFSET_PAIR = 59;
const MINUTES_PER_HOUR = 60;
const HOURS_PER_DAY = 24;
const LAST_HOUR = 23;
const LAST_MINUTE = 59;
const LEAP_SECOND = 60;
const ZULU = "Z";

/** The place after a second's fraction: a point and up to nine digits, which Java's `ISO_LOCAL_TIME` takes. */
const afterFraction = (text: string, place: number): number => {
  if (text[place] !== ".") {
    return place;
  }
  let end = place + 1;
  while (end < place + 1 + MOST_FRACTION_DIGITS && isDigitAt(text, end)) {
    end += 1;
  }
  return end;
};

/** The offset in minutes at a place, as `appendOffset("+HH:MM", "Z")` reads it, with the place after it. */
const offsetAt = (text: string, place: number): { minutes: number; end: number } | undefined => {
  if (text.slice(place, place + 1).toUpperCase() === ZULU) {
    return { minutes: 0, end: place + 1 };
  }
  const sign = text[place];
  const hours = numberAt(text, place + 1, place + 1 + PAIR);
  const minutes =
    text[place + 1 + PAIR] === ":"
      ? numberAt(text, place + PAIR + PAIR, place + PAIR + PAIR + PAIR)
      : undefined;
  if ((sign !== "+" && sign !== "-") || hours === undefined || minutes === undefined) {
    return undefined;
  }
  if (hours > MOST_OFFSET_HOURS || minutes > MOST_OFFSET_PAIR) {
    return undefined;
  }
  const total = hours * MINUTES_PER_HOUR + minutes;
  return { minutes: sign === "-" ? -total : total, end: place + PAIR + PAIR + PAIR };
};

/** A time as Java's lenient, case-blind formatter of networknt reads it from the start of a text, or none. */
const readTimeOf = (text: string): ReadTime | undefined => {
  const hour = numberAt(text, 0, PAIR);
  const minute = text[PAIR] === ":" ? numberAt(text, PAIR + 1, PAIR + 1 + PAIR) : undefined;
  if (hour === undefined || minute === undefined) {
    return undefined;
  }
  const secondsAt = PAIR + 1 + PAIR;
  const second = text[secondsAt] === ":" ? numberAt(text, secondsAt + 1, secondsAt + 1 + PAIR) : undefined;
  const offset = offsetAt(text, second === undefined ? secondsAt : afterFraction(text, secondsAt + 1 + PAIR));
  return offset === undefined ? undefined : { hour, minute, second, offsetMinutes: offset.minutes };
};

/** Whether a time out of the usual range is the leap second 23:59:60 in UTC, as networknt's `TimeFormat` asks. */
const isLeapSecond = ({ hour, minute, second, offsetMinutes }: ReadTime): boolean => {
  let utcHour = hour - Math.trunc(offsetMinutes / MINUTES_PER_HOUR);
  let utcMinute = minute - (offsetMinutes % MINUTES_PER_HOUR);
  if (utcMinute < 0) {
    utcHour -= 1;
    utcMinute += MINUTES_PER_HOUR;
  }
  if (utcHour < 0) {
    utcHour += HOURS_PER_DAY;
  }
  return second === LEAP_SECOND && utcMinute === LAST_MINUTE && utcHour === LAST_HOUR;
};

/**
 * Whether a text is a time as networknt 1.5.9 judges it: a `Z` only at the end, seconds and an offset required,
 * and any signs after the offset left unread, as `DateTimeFormatter.parseUnresolved` leaves them.
 */
export const isTime: FormatTest = (text) => {
  const zulu = text.indexOf(ZULU);
  const time = zulu === -1 || zulu === text.length - 1 ? readTimeOf(text) : undefined;
  if (time?.second === undefined) {
    return false;
  }
  const isUsual = time.second <= LAST_MINUTE && time.minute <= LAST_MINUTE && time.hour <= LAST_HOUR;
  return isUsual || isLeapSecond(time);
};

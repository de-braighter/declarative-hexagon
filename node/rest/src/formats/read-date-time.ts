import { isDigitAt, numberAt } from "./digits.ts";

/** A date and a time as ethlo ITU 1.14.0 reads them, before any check of the calendar. */
export interface ReadDateTime {
  readonly year: number;
  readonly month: number;
  readonly day: number;
  readonly hour: number;
  readonly minute: number;
  readonly second: number;
  /** The offset as hours and minutes, both negative west of UTC; none when the text names no offset. */
  readonly offset: { readonly hours: number; readonly minutes: number } | undefined;
}

/** The places of ethlo's fixed form `YYYY-MM-DDTHH:MM:SS`, by the field that starts there. */
const At = { month: 5, day: 8, separator: 10, hour: 11, minute: 14, second: 17, afterSecond: 19 } as const;
const PAIR = 2;
const YEAR_DIGITS = 4;
const OFFSET_LENGTH = 6;
const MOST_FRACTION_DIGITS = 9;
const SEPARATORS = ["T", "t", " "] as const;
const ZULUS = ["Z", "z"] as const;
const UTC = { hours: 0, minutes: 0 } as const;

type Offset = NonNullable<ReadDateTime["offset"]>;

/** What ethlo reads after the seconds: an offset or none, or nothing when it refuses the text. */
type Ending = { readonly offset: Offset | undefined } | undefined;

const isZulu = (sign: string | undefined): boolean => ZULUS.some((zulu) => zulu === sign);

/** The offset that starts at a place, as ethlo's `parseTimezone` reads it; it reads no colon between the pairs. */
const offsetAt = (text: string, place: number): Ending => {
  if (isZulu(text[place])) {
    return text.length > place + 1 ? undefined : { offset: UTC };
  }
  const sign = text[place];
  const hours = numberAt(text, place + 1, place + 1 + PAIR);
  const minutes = numberAt(text, place + 1 + PAIR + 1, place + OFFSET_LENGTH);
  if ((sign !== "+" && sign !== "-") || hours === undefined || minutes === undefined) {
    return undefined;
  }
  if (text.length > place + OFFSET_LENGTH || (sign === "-" && hours === 0 && minutes === 0)) {
    return undefined;
  }
  return { offset: sign === "-" ? { hours: -hours, minutes: -minutes } : { hours, minutes } };
};

/** What follows a fraction of a second: one to nine digits, then an offset or the end of the text. */
const endingAfterFraction = (text: string): Ending => {
  let end = At.afterSecond + 1;
  while (isDigitAt(text, end)) {
    end += 1;
  }
  const digits = end - At.afterSecond - 1;
  if (digits === 0 || digits > MOST_FRACTION_DIGITS) {
    return undefined;
  }
  return end === text.length ? { offset: undefined } : offsetAt(text, end);
};

/** What follows the seconds; a `Z` right after them ends the reading, however many signs follow, as in ethlo. */
const endingAfterSeconds = (text: string): Ending => {
  const sign = text[At.afterSecond];
  if (sign === undefined) {
    return { offset: undefined };
  }
  if (sign === ".") {
    return endingAfterFraction(text);
  }
  return isZulu(sign) ? { offset: UTC } : offsetAt(text, At.afterSecond);
};

/** The year, the month and the day at the start of a text, written `YYYY-MM-DD`. */
const dateOf = (text: string): Pick<ReadDateTime, "year" | "month" | "day"> | undefined => {
  const year = numberAt(text, 0, YEAR_DIGITS);
  const month = text[YEAR_DIGITS] === "-" ? numberAt(text, At.month, At.month + PAIR) : undefined;
  const day = text[At.day - 1] === "-" ? numberAt(text, At.day, At.day + PAIR) : undefined;
  return year === undefined || month === undefined || day === undefined ? undefined : { year, month, day };
};

/** The hour, the minute and the second after the separator, written `HH:MM:SS`. */
const timeOf = (text: string): Pick<ReadDateTime, "hour" | "minute" | "second"> | undefined => {
  const isSeparated = SEPARATORS.some((separator) => separator === text[At.separator]);
  const hour = isSeparated ? numberAt(text, At.hour, At.hour + PAIR) : undefined;
  const minute = text[At.minute - 1] === ":" ? numberAt(text, At.minute, At.minute + PAIR) : undefined;
  const second = text[At.second - 1] === ":" ? numberAt(text, At.second, At.second + PAIR) : undefined;
  return hour === undefined || minute === undefined || second === undefined
    ? undefined
    : { hour, minute, second };
};

/**
 * A date and a time as ethlo ITU 1.14.0's `ITU.parseDateTime` reads them, or none where it refuses the text.
 * A text that ends after the minutes, or names an offset there, it refuses, since a date-time needs seconds.
 */
export const readDateTimeOf = (text: string): ReadDateTime | undefined => {
  const date = dateOf(text);
  const time = date === undefined ? undefined : timeOf(text);
  const ending = time === undefined ? undefined : endingAfterSeconds(text);
  return date === undefined || time === undefined || ending === undefined
    ? undefined
    : { ...date, ...time, ...ending };
};

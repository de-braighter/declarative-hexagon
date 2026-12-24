import { isDayOfCalendar } from "./calendar.ts";
import { isAfterLastKnown, isLeapSecondMonth } from "./leap-seconds.ts";
import type { FormatTest } from "./patterns.ts";
import { type ReadDateTime, readDateTimeOf } from "./read-date-time.ts";

const LAST_HOUR = 23;
const LAST_MINUTE = 59;
const LEAP_SECOND = 60;
const MOST_OFFSET_HOURS = 18;
const MINUTES_PER_HOUR = 60;
const DECEMBER = 12;
const LAST_OF_DECEMBER = 31;
const JUNE = 6;
const LAST_OF_JUNE = 30;
const UTC = { hours: 0, minutes: 0 } as const;

/** Whether Java's `ZoneOffset.ofHoursMinutes` takes an offset: up to 18 hours, and minutes below an hour. */
const isZoneOffset = ({ hours, minutes }: NonNullable<ReadDateTime["offset"]>): boolean =>
  Math.abs(hours) <= MOST_OFFSET_HOURS &&
  Math.abs(minutes) <= LAST_MINUTE &&
  (Math.abs(hours) < MOST_OFFSET_HOURS || minutes === 0);

/** Whether Java's `OffsetDateTime.of` takes the fields with a second, which is never a leap second there. */
const isOffsetDateTime = (dateTime: ReadDateTime, second: number): boolean =>
  isDayOfCalendar(dateTime.year, dateTime.month, dateTime.day) &&
  dateTime.hour <= LAST_HOUR &&
  dateTime.minute <= LAST_MINUTE &&
  second <= LAST_MINUTE &&
  isZoneOffset(dateTime.offset ?? UTC);

/** Whether a day ends a half year, the only days that ethlo gives a leap second. */
const isEndOfHalfYear = ({ month, day }: ReadDateTime): boolean =>
  (month === DECEMBER && day === LAST_OF_DECEMBER) || (month === JUNE && day === LAST_OF_JUNE);

/** Whether the time is 23:59 in UTC, as ethlo computes it: without carrying the hour past midnight. */
const isLastMinuteInUtc = ({ hour, minute, offset = UTC }: ReadDateTime): boolean => {
  const offsetMinutes = offset.hours * MINUTES_PER_HOUR + offset.minutes;
  const utcHour = hour - Math.trunc(offsetMinutes / MINUTES_PER_HOUR);
  const utcMinute = minute - (offsetMinutes % MINUTES_PER_HOUR);
  return utcHour === LAST_HOUR && utcMinute === LAST_MINUTE;
};

/**
 * Whether ethlo takes a second 60 as a leap second, and the Java build's validator then accepts the text. ethlo
 * raises a leap second only in a month it lists, or after the last it lists; the validator accepts only the first.
 */
const isAcceptedLeapSecond = (dateTime: ReadDateTime): boolean | undefined => {
  const { year, month } = dateTime;
  const isListed = isLeapSecondMonth(year, month);
  const isRaised =
    (isListed || isAfterLastKnown(year, month)) && isEndOfHalfYear(dateTime) && isLastMinuteInUtc(dateTime);
  return isRaised ? isListed && isOffsetDateTime(dateTime, LAST_MINUTE) : undefined;
};

/**
 * Whether a text is a date-time as networknt 1.5.9 judges it through ethlo ITU 1.14.0. A leap second may stand
 * without an offset, since ethlo raises it before it asks for one; any other date-time needs its offset.
 */
export const isDateTime: FormatTest = (text) => {
  const dateTime = readDateTimeOf(text);
  if (dateTime === undefined) {
    return false;
  }
  if (dateTime.second === LEAP_SECOND && dateTime.month >= 1 && dateTime.month <= DECEMBER) {
    const leap = isAcceptedLeapSecond(dateTime);
    if (leap !== undefined) {
      return leap;
    }
  }
  return dateTime.offset !== undefined && isOffsetDateTime(dateTime, dateTime.second);
};

/** A date as RFC 3339 writes it, full-date: four digits of the year, two of the month and two of the day. */
const FULL_DATE = /^(\d{4})-(\d{2})-(\d{2})$/;

const MONTHS = 12;
const LONGEST_FEBRUARY = 29;
const FEBRUARY = 2;
const DAYS_OF_MONTHS = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31] as const;

/** Whether a text is a date of the calendar in the form of RFC 3339, as the format date asks. */
export const isFullDate = (text: string): boolean => {
  const [, year = "", month = "", day = ""] = FULL_DATE.exec(text) ?? [];
  const monthNumber = Number(month);
  const dayNumber = Number(day);
  if (year === "" || monthNumber < 1 || monthNumber > MONTHS || dayNumber < 1) {
    return false;
  }
  const longest =
    monthNumber === FEBRUARY && isLeapYear(Number(year)) ? LONGEST_FEBRUARY : DAYS_OF_MONTHS[monthNumber - 1];
  return dayNumber <= (longest ?? 0);
};

const LEAP_EVERY = 4;
const NO_LEAP_EVERY = 100;
const LEAP_AGAIN_EVERY = 400;

const isLeapYear = (year: number): boolean =>
  (year % LEAP_EVERY === 0 && year % NO_LEAP_EVERY !== 0) || year % LEAP_AGAIN_EVERY === 0;

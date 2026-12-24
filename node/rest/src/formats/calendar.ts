const MONTHS = 12;
const LONGEST_FEBRUARY = 29;
const FEBRUARY = 2;
const DAYS_OF_MONTHS = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31] as const;
const LEAP_EVERY = 4;
const NO_LEAP_EVERY = 100;
const LEAP_AGAIN_EVERY = 400;

const isLeapYear = (year: number): boolean =>
  (year % LEAP_EVERY === 0 && year % NO_LEAP_EVERY !== 0) || year % LEAP_AGAIN_EVERY === 0;

/** Whether a year, a month and a day name a day of the Gregorian calendar, as Java's `LocalDate.of` checks it. */
export const isDayOfCalendar = (year: number, month: number, day: number): boolean => {
  if (month < 1 || month > MONTHS || day < 1) {
    return false;
  }
  const longest = month === FEBRUARY && isLeapYear(year) ? LONGEST_FEBRUARY : DAYS_OF_MONTHS[month - 1];
  return day <= (longest ?? 0);
};

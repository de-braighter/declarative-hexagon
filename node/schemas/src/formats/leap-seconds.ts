/**
 * The months that end in a leap second, as ethlo ITU 1.14.0 lists them in its `leap_second_dates.csv`, which the
 * Java build's validator reads. The list is kept as ethlo writes it: it names 1989-12 twice and not 1979-12.
 */
const LEAP_SECOND_MONTHS: ReadonlySet<string> = new Set(
  (
    "1971-12 1972-06 1972-12 1973-12 1974-12 1975-12 1976-12 1977-12 1978-12 1989-12 1981-06 1982-06 1983-06 " +
    "1985-06 1988-12 1989-12 1990-12 1992-06 1993-06 1994-06 1995-12 1997-06 1998-12 2005-12 2008-12 2012-06 " +
    "2015-06 2016-12"
  ).split(" "),
);

const LAST_KNOWN_YEAR = 2016;
const LAST_KNOWN_MONTH = 12;
const MONTHS_PER_YEAR = 12;
const YEAR_DIGITS = 4;
const MONTH_DIGITS = 2;

/** The month as ethlo's list writes it, such as 2016-12. */
const monthTextOf = (year: number, month: number): string =>
  `${String(year).padStart(YEAR_DIGITS, "0")}-${String(month).padStart(MONTH_DIGITS, "0")}`;

/** Whether ethlo lists a month as one that ends in a leap second. */
export const isLeapSecondMonth = (year: number, month: number): boolean =>
  LEAP_SECOND_MONTHS.has(monthTextOf(year, month));

/** Whether a month lies after the last month that ethlo lists, where it takes any leap second at its end. */
export const isAfterLastKnown = (year: number, month: number): boolean =>
  year * MONTHS_PER_YEAR + month > LAST_KNOWN_YEAR * MONTHS_PER_YEAR + LAST_KNOWN_MONTH;

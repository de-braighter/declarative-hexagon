/** The day that it is now where the application works, as the contract writes a date. */
export type Today = () => string;

/** The variable that names the time zone in which a day begins. */
export const TIME_ZONE = "TIME_ZONE";

/** The names that both builds know: UTC, or a region with a place. */
const TIME_ZONE_NAME = /^(?:UTC|[A-Z][A-Za-z_]+(?:\/[A-Z][A-Za-z0-9_+-]*)+)$/;

/** The day in the time zone of the environment, which is UTC where it names none. */
export const todayOf = (
  environment: Readonly<Record<string, string | undefined>>,
  clock: () => Date = () => new Date(),
): Today => {
  const days = daysIn(environment[TIME_ZONE] ?? "UTC");
  return () => {
    const parts = new Map(days.formatToParts(clock()).map(({ type, value }) => [type, value]));
    return `${parts.get("year")}-${parts.get("month")}-${parts.get("day")}`;
  };
};

const daysIn = (timeZone: string): Intl.DateTimeFormat => {
  const problem = `${TIME_ZONE} must be the name of a time zone, such as Europe/Zurich, or UTC`;
  if (!TIME_ZONE_NAME.test(timeZone)) {
    throw new Error(problem);
  }
  try {
    return new Intl.DateTimeFormat("en-u-ca-gregory-nu-latn", {
      timeZone,
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    });
  } catch {
    throw new Error(problem);
  }
};

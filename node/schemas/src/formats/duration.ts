import { wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";

/**
 * The strict pattern of networknt's `DurationFormat`, which the Java build's validator uses: weeks alone, or
 * years, months and days with a time of hours, minutes and whole seconds, in any case of the letters.
 * The pattern is written there as `^(?:P\d+W)|(?:P…)$`; a whole match of it is a whole match of one alternative.
 */
const STRICT_DURATION = wholeOf(
  "(?:P[0-9]+W)|(?:P(?:[0-9]+Y)?(?:[0-9]+M)?(?:[0-9]+D)?(?:T(?:[0-9]+H)?(?:[0-9]+M)?(?:[0-9]+S)?)?)",
  "i",
);

const DESIGNATORS_WITHOUT_VALUE = ["P", "T"] as const;

/** Whether a text is a duration as networknt judges it; one that ends in `P` or `T` names no value. */
export const isDuration: FormatTest = (text) =>
  !DESIGNATORS_WITHOUT_VALUE.some((designator) => text.endsWith(designator)) && STRICT_DURATION.test(text);

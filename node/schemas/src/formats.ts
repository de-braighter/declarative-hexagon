import type { Format } from "ajv";
import { isDateTime } from "./formats/date-time.ts";
import { isDuration } from "./formats/duration.ts";
import { isEmail } from "./formats/email.ts";
import { isFullDate } from "./formats/full-date.ts";
import { isIpv6 } from "./formats/ipv6.ts";
import { patternFormatsByName } from "./formats/patterns.ts";
import { isStyle } from "./formats/style.ts";
import { isTime } from "./formats/time.ts";
import { isUri, isUriReference } from "./formats/uri.ts";
import { isUriTemplate } from "./formats/uri-template.ts";

/**
 * The formats of networknt 1.5.9 that the Node.js build does not judge: the IDN formats and regex, whose checks
 * rest on Java's tables of Unicode and its own engine of regular expressions. It refuses to start a contract that
 * names one, so no text passes a check in one build that the other refuses.
 */
export const UNCHECKED_FORMATS: ReadonlySet<string> = new Set([
  "idn-email",
  "idn-hostname",
  "iri",
  "iri-reference",
  "regex",
]);

/** Each format that both builds assert, by its name, judged as the Java build's validator judges it. */
export const formatsByName: Readonly<Record<string, Format>> = {
  ...patternFormatsByName,
  date: isFullDate,
  "date-time": isDateTime,
  duration: isDuration,
  email: isEmail,
  ipv6: isIpv6,
  style: isStyle,
  time: isTime,
  uri: isUri,
  "uri-reference": isUriReference,
  "uri-template": isUriTemplate,
};

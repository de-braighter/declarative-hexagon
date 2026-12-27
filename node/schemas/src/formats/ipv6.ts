import { javaTrimmed, wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";

const BYTE = "(25[0-5]|2[0-4][0-9]|1[0-9][0-9]|[1-9]?[0-9])";
const IPV4 = `(${BYTE}(\\.${BYTE}){3})`;
const GROUP = "[0-9A-Fa-f]{1,4}";

/**
 * The pattern of networknt's `IPv6Format`, one alternative per count of leading groups, as it is written there.
 * Its blanks and its zone id never match, since the format refuses both before the pattern judges a text.
 */
const IPV6 = wholeOf(
  [
    `((${GROUP}:){7}(${GROUP}|:))`,
    `((${GROUP}:){6}(:${GROUP}|${IPV4}|:))`,
    `((${GROUP}:){5}(((:${GROUP}){1,2})|:${IPV4}|:))`,
    `((${GROUP}:){4}(((:${GROUP}){1,3})|((:${GROUP})?:${IPV4})|:))`,
    `((${GROUP}:){3}(((:${GROUP}){1,4})|((:${GROUP}){0,2}:${IPV4})|:))`,
    `((${GROUP}:){2}(((:${GROUP}){1,5})|((:${GROUP}){0,3}:${IPV4})|:))`,
    `((${GROUP}:){1}(((:${GROUP}){1,6})|((:${GROUP}){0,4}:${IPV4})|:))`,
    `(:(((:${GROUP}){1,7})|((:${GROUP}){0,5}:${IPV4})|:))`,
  ].join("|"),
);

const ZONE = "%";

/** Whether a text is an IPv6 address, as networknt judges it: without blanks at its ends and without a zone. */
export const isIpv6: FormatTest = (text) =>
  javaTrimmed(text) === text && !text.includes(ZONE) && IPV6.test(text);

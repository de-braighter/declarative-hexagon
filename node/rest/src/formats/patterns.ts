import { BY_CODE_POINTS, JavaClass, wholeOf } from "./java-text.ts";

const { control, hexDigit, space, word } = JavaClass;

const OCTET = "([0-9]|[1-9][0-9]|1[0-9][0-9]|2[0-4][0-9]|25[0-5])";
const LABEL = "([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])";
const ESCAPE = `%${hexDigit}{2}`;
const VARIABLE = `((${word}|${ESCAPE})(\\.?(${word}|${ESCAPE}))*(:[1-9][0-9]{0,3}|\\*)?)`;
const COLOR_BYTE = "\\b([0-9]|[1-9][0-9]|1[0-9][0-9]|2[0-4][0-9]|25[0-5])\\b";
const COLOR_SHARE = "([0-9]?[0-9]%|100%)+";
const COLOR_NAMES =
  "aqua|black|blue|fuchsia|gray|green|lime|maroon|navy|olive|orange|purple|red|silver|teal|white|yellow";

/**
 * The formats that the Java build's validator, networknt 1.5.9, judges by a pattern, each written as it is there,
 * with Java's classes spelled out (`\d` and `\w` are ASCII there). A text is of the format when the whole of it
 * matches, as Java's `Matcher.matches` asks. The last six formats here, and style, stand in no draft of JSON Schema, but
 * networknt asserts them, so the Node.js build does too. Where networknt's pattern backtracks for a time that grows
 * with the square of a text, the one here is written so it cannot, and matches the same texts: utc-millisec is
 * `[0-9]+(\.?[0-9]+)?` there.
 */
const PATTERNS_BY_FORMAT: Readonly<Record<string, string>> = {
  hostname: `${LABEL}(\\.${LABEL})*`,
  ipv4: `(${OCTET}\\.){3}${OCTET}`,
  "json-pointer": "(/([^/#~]|[~](?=[01]))*)*",
  "relative-json-pointer": "(0|([1-9][0-9]*))(#|(/([^/#~]|[~](?=[01]))*)*)",
  "uri-template": `([^${control}"'%<>\\^\`\\{|\\}]|${ESCAPE}|\\{[+#./;?&=,!@|]?${VARIABLE}(,${VARIABLE})*\\})*`,
  uuid: `${hexDigit}{8}-${hexDigit}{4}-${hexDigit}{4}-${hexDigit}{4}-${hexDigit}{12}`,
  alpha: "[a-zA-Z]+",
  alphanumeric: "[a-zA-Z0-9]+",
  color:
    `(#?([0-9A-Fa-f]{3,6})\\b)|(${COLOR_NAMES.split("|").join(")|(")})` +
    `|(rgb\\(${space}*${COLOR_BYTE}${space}*,${space}*${COLOR_BYTE}${space}*,${space}*${COLOR_BYTE}${space}*\\))` +
    `|(rgb\\(${space}*${COLOR_SHARE}${space}*,${space}*${COLOR_SHARE}${space}*,${space}*${COLOR_SHARE}${space}*\\))`,
  "ip-address": "(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)",
  phone: "\\+(?:[0-9] ?){6,14}[0-9]",
  "utc-millisec": "[0-9]+(\\.[0-9]+)?",
};

/** A test whether a whole text matches the pattern of a format. */
export type FormatTest = (text: string) => boolean;

const testOf = (source: string): FormatTest => {
  const pattern = wholeOf(source, BY_CODE_POINTS);
  return (text) => pattern.test(text);
};

/** Each format that a pattern judges, by its name. */
export const patternFormatsByName: Readonly<Record<string, FormatTest>> = Object.fromEntries(
  Object.entries(PATTERNS_BY_FORMAT).map(([name, source]) => [name, testOf(source)]),
);

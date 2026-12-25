import type { NimbusJson } from "./nimbus-json.ts";

/** What Java takes for white space: Character.isWhitespace, never a space that does not break. */
const JAVA_WHITE_SPACE =
  "\\t\\n\\v\\f\\r\\u001C-\\u001F \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000";
const JAVA_BLANK = new RegExp(`^[${JAVA_WHITE_SPACE}]*$`);
const JAVA_STRIPPED = new RegExp(`^[${JAVA_WHITE_SPACE}]+|[${JAVA_WHITE_SPACE}]+$`, "g");

/** The text without white space at its ends, as Java's String.strip takes it. */
export const javaStrippedOf = (text: string): string => text.replace(JAVA_STRIPPED, "");

/** Whether Java's String.isBlank, and so Nimbus's StringUtils.isBlank, holds the text blank. */
export const isJavaBlank = (text: string): boolean => JAVA_BLANK.test(text);

/** A number as Java holds it: a Long where its text is an integer that fits, else a Double. */
export class JavaNumber {
  readonly value: number;
  /** As String.valueOf writes it, such as 5 or 1.0E21. */
  readonly text: string;
  constructor(value: number, text: string) {
    this.value = value;
    this.text = text;
  }
}

/** Java writes a Double in plain digits from one thousandth up to ten million, else with an exponent. */
const PLAIN_FROM = 1e-3;
const PLAIN_BELOW = 1e7;

/** Double.toString: the shortest digits, plain with one digit after the point at least, or with an exponent. */
export const javaDoubleTextOf = (value: number): string => {
  if (value === 0) {
    return Object.is(value, -0) ? "-0.0" : "0.0";
  }
  const size = Math.abs(value);
  if (size >= PLAIN_FROM && size < PLAIN_BELOW) {
    const plain = String(value);
    return plain.includes(".") ? plain : `${plain}.0`;
  }
  const [digits = "", exponent = "0"] = value.toExponential().split("e");
  const mantissa = digits.includes(".") ? digits : `${digits}.0`;
  return `${mantissa}E${Number(exponent)}`;
};

/** String.valueOf of a value that Nimbus read: a list as [a, b] and an object as {name=value}. */
export const javaTextOf = (value: NimbusJson | undefined): string => {
  if (value === undefined || value === null) {
    return "null";
  }
  if (value instanceof JavaNumber) {
    return value.text;
  }
  if (Array.isArray(value)) {
    return `[${value.map(javaTextOf).join(", ")}]`;
  }
  if (value instanceof Map) {
    return `{${[...value].map(([name, member]) => `${name}=${javaTextOf(member)}`).join(", ")}}`;
  }
  return String(value);
};

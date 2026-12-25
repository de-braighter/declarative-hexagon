/** What Java's URLEncoder leaves as it is; every other sign becomes %XX of its bytes of UTF-8, a space a plus. */
const UNRESERVED = /^[A-Za-z0-9.\-*_]$/;
/** A half of a surrogate pair without its other half, which Java's encoder of UTF-8 writes as a question mark. */
const LONE_SURROGATE = /^[\uD800-\uDFFF]$/;
const QUESTION_MARK = "%3F";
const HEX = 16;
const ESCAPE_DIGITS = 2;
const UTF8 = new TextEncoder();

/** A text for a URL or a cookie, as Java's URLEncoder.encode writes it with UTF-8. */
export const formEncodedOf = (text: string): string => [...text].map(formEncodedSignOf).join("");

const formEncodedSignOf = (sign: string): string => {
  if (sign === " ") {
    return "+";
  }
  if (UNRESERVED.test(sign)) {
    return sign;
  }
  if (LONE_SURROGATE.test(sign)) {
    return QUESTION_MARK;
  }
  return [...UTF8.encode(sign)]
    .map((byte) => `%${byte.toString(HEX).toUpperCase().padStart(ESCAPE_DIGITS, "0")}`)
    .join("");
};

/**
 * Pieces of Java's regular expressions, written for JavaScript, since the two read some classes differently.
 * Java's `\s` holds six ASCII signs, its `.` stops at five line terminators, and its POSIX classes are ASCII only.
 */
export const JavaClass = {
  space: "[ \\t\\n\\x0B\\f\\r]",
  notSpace: "[^ \\t\\n\\x0B\\f\\r]",
  anyButLineEnd: "[^\\n\\r\\u0085\\u2028\\u2029]",
  control: "\\x00-\\x1F\\x7F",
  hexDigit: "[0-9A-Fa-f]",
  word: "[A-Za-z0-9_]",
} as const;

/** A pattern that must match a whole text, as Java's `Matcher.matches` asks, never only a part of it. */
export const wholeOf = (source: string, flags = ""): RegExp => new RegExp(`^(?:${source})$`, flags);

/** The flags of a pattern that reads code points, as Java reads a text, and not UTF-16 units. */
export const BY_CODE_POINTS = "u";

/** Java's `String.trim`: it takes away every sign up to the space at both ends, and no other blank. */
export const javaTrimmed = (text: string): string => {
  let start = 0;
  let end = text.length;
  while (start < end && text.charCodeAt(start) <= SPACE) {
    start += 1;
  }
  while (end > start && text.charCodeAt(end - 1) <= SPACE) {
    end -= 1;
  }
  return text.slice(start, end);
};

const SPACE = 0x20;

/** Java's `String.split` with a plain separator and no limit: it drops the empty parts at the end,
 * but answers a text without the separator whole, also an empty one. */
export const javaSplit = (text: string, separator: string): string[] => {
  if (!text.includes(separator)) {
    return [text];
  }
  const parts = text.split(separator);
  while (parts.length > 0 && parts[parts.length - 1] === "") {
    parts.pop();
  }
  return parts;
};

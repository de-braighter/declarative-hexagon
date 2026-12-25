/**
 * What Java's Character.isWhitespace takes for white space, which String.strip and String.isBlank go by: the
 * separators of Unicode but the spaces that do not break, and the controls of a tab, a line and a file.
 */
const WHITE_SPACE =
  "[\\t\\n\\v\\f\\r\\u001C-\\u001F \\u1680\\u2000-\\u2006\\u2008-\\u200A\\u2028\\u2029\\u205F\\u3000]";

const AROUND = new RegExp(`^${WHITE_SPACE}+|${WHITE_SPACE}+$`, "g");

/** The text without white space at its ends, as Java's String.strip gives it. */
export const strippedOf = (text: string): string => text.replace(AROUND, "");

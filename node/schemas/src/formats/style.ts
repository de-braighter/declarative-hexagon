import { BY_CODE_POINTS, JavaClass, wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";

/**
 * networknt's pattern of the format style, `\s*(.+?):\s*([^;]+);?`, which needs time that grows with the square of
 * a text, in Java and in JavaScript alike. It stays the definition, and the tests compare `isStyle` with it.
 */
export const STYLE_PATTERN = wholeOf(
  `${JavaClass.space}*(${JavaClass.anyButLineEnd}+?):${JavaClass.space}*([^;]+);?`,
  BY_CODE_POINTS,
);

const JAVA_SPACE = new RegExp(`^${JavaClass.space}$`);
const LINE_END = /[\n\r\u0085\u2028\u2029]/;

/** The count of Java's blanks at the start of a text. */
const leadingBlanksOf = (text: string): number => {
  let count = 0;
  while (count < text.length && JAVA_SPACE.test(text.charAt(count))) {
    count += 1;
  }
  return count;
};

/** For each place, the place of the last line end before it, or -1. */
const lastLineEndsOf = (text: string): number[] => {
  const lastLineEnds = [-1];
  for (let place = 0; place < text.length; place += 1) {
    lastLineEnds.push(LINE_END.test(text.charAt(place)) ? place : (lastLineEnds[place] ?? -1));
  }
  return lastLineEnds;
};

/**
 * Whether a text is of the format style, as the pattern judges it, in time that grows with the text: a colon
 * whose name before it, past blanks, holds no line end, and whose value after it holds no `;` but at its end.
 */
export const isStyle: FormatTest = (text) => {
  const blanks = leadingBlanksOf(text);
  const lastLineEnds = lastLineEndsOf(text);
  const valueEnd = text.endsWith(";") ? text.length - 1 : text.length;
  const lastSemicolon = text.lastIndexOf(";", valueEnd - 1);
  const isNamedAt = (colon: number): boolean =>
    colon > 0 && (lastLineEnds[colon] ?? -1) < Math.min(blanks, colon - 1);
  const isValuedAt = (colon: number): boolean => valueEnd - colon - 1 >= 1 && lastSemicolon < colon;
  let colon = text.indexOf(":");
  while (colon !== -1 && !(isNamedAt(colon) && isValuedAt(colon))) {
    colon = text.indexOf(":", colon + 1);
  }
  return colon !== -1;
};

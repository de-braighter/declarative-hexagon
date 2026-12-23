// What a file of Excel cannot hold, and how a text is stored so that Excel reads it back unchanged.

/** Excel shows no row higher than 409 points. */
export const HIGHEST_ROW = 400;
const LONGEST_TEXT = 32767;
const SHOWN_START = 40;
/** Excel reads _x0041_ as the letter A, so the underscore of such a text is written that way itself. */
const CODED_SIGN = /_(?=x[0-9A-Fa-f]{4}_)/g;
const CODED_UNDERSCORE = "_x005F_";

export function storedText(text: string): string {
  if (text.length > LONGEST_TEXT) {
    const start = text.slice(0, SHOWN_START);
    throw new Error(
      `Excel allows at most ${LONGEST_TEXT} characters per cell, the text "${start}…" has ${text.length}`,
    );
  }
  return text.replace(CODED_SIGN, CODED_UNDERSCORE);
}

/** The short escapes of JSON that Jackson writes, by the character they stand for. */
const SHORT_ESCAPES: ReadonlyMap<string, string> = new Map([
  ['"', '\\"'],
  ["\\", "\\\\"],
  ["\b", "\\b"],
  ["\f", "\\f"],
  ["\n", "\\n"],
  ["\r", "\\r"],
  ["\t", "\\t"],
]);

/** The first character that JSON lets stand as it is. */
const FIRST_PLAIN = 0x20;
const FIRST_SURROGATE = 0xd800;
const LAST_SURROGATE = 0xdfff;
const HEX = 16;
const ESCAPE_DIGITS = 4;

/**
 * A text as Jackson writes it in JSON: a quote, a backslash and the controls with short escapes where they have
 * one, else as \u with capital hex digits, and every half of a surrogate pair escaped on its own, since Jackson
 * does not combine surrogates when it writes UTF-8.
 */
export const jsonStringOf = (text: string): string => {
  let written = '"';
  for (let position = 0; position < text.length; position += 1) {
    written += escapedOf(text, position);
  }
  return `${written}"`;
};

const escapedOf = (text: string, position: number): string => {
  const character = text.charAt(position);
  const short = SHORT_ESCAPES.get(character);
  if (short !== undefined) {
    return short;
  }
  const code = text.charCodeAt(position);
  const isEscaped = code < FIRST_PLAIN || (code >= FIRST_SURROGATE && code <= LAST_SURROGATE);
  return isEscaped ? `\\u${code.toString(HEX).toUpperCase().padStart(ESCAPE_DIGITS, "0")}` : character;
};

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
 * Where Jackson writes a text of JSON: into bytes of UTF-8, where it escapes every half of a surrogate pair on its
 * own, since it does not combine them, or into a String, as writeValueAsString does, where it leaves them as they are.
 */
export const JsonTarget = { bytes: "bytes", text: "text" } as const;
export type JsonTarget = (typeof JsonTarget)[keyof typeof JsonTarget];

/**
 * A text as Jackson writes it in JSON: a quote, a backslash and the controls with short escapes where they have
 * one, else as \u with capital hex digits, and a surrogate as the target asks.
 */
export const jsonStringOf = (text: string, target: JsonTarget = JsonTarget.bytes): string => {
  let written = '"';
  for (let position = 0; position < text.length; position += 1) {
    written += escapedOf(text, position, target);
  }
  return `${written}"`;
};

const escapedOf = (text: string, position: number, target: JsonTarget): string => {
  const character = text.charAt(position);
  const short = SHORT_ESCAPES.get(character);
  if (short !== undefined) {
    return short;
  }
  const code = text.charCodeAt(position);
  const isSurrogate = code >= FIRST_SURROGATE && code <= LAST_SURROGATE;
  const isEscaped = code < FIRST_PLAIN || (isSurrogate && target === JsonTarget.bytes);
  return isEscaped ? `\\u${code.toString(HEX).toUpperCase().padStart(ESCAPE_DIGITS, "0")}` : character;
};

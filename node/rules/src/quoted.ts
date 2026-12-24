import { InvalidRule, require } from "./invalid.ts";

/** The escapes of one character, as the Java lexer reads them. */
const SIMPLE_ESCAPES: ReadonlyMap<string, string> = new Map([
  ["\\", "\\"],
  ["'", "'"],
  ['"', '"'],
  ["n", "\n"],
  ["r", "\r"],
  ["t", "\t"],
  ["b", "\b"],
  ["f", "\f"],
  ["a", "\u0007"],
  ["v", "\u000b"],
]);
/** The count of hexadecimal digits after `\x`, `\u` and `\U`. */
const HEX_DIGITS: ReadonlyMap<string, number> = new Map([
  ["x", 2],
  ["u", 4],
  ["U", 8],
]);
const MAX_CODE_POINT = 0x10ffff;
const HEX = /^[0-9a-fA-F]+$/;

interface Read {
  readonly text: string;
  readonly end: number;
}

function codePointAt(source: string, start: number, digits: number): Read {
  require(start + digits <= source.length, "unfinished Unicode escape");
  const hex = source.slice(start, start + digits);
  require(HEX.test(hex), "invalid Unicode escape");
  const point = Number.parseInt(hex, 16);
  require(point <= MAX_CODE_POINT, "invalid Unicode code point");
  return { text: String.fromCodePoint(point), end: start + digits };
}

function escapeAt(source: string, start: number): Read {
  require(start < source.length, "unfinished escape");
  const escaped = source.charAt(start);
  const simple = SIMPLE_ESCAPES.get(escaped);
  if (simple !== undefined) {
    return { text: simple, end: start + 1 };
  }
  const digits = HEX_DIGITS.get(escaped);
  require(digits !== undefined, `unsupported string escape '${escaped}'`);
  return codePointAt(source, start + 1, digits);
}

/** The text of a literal in single or double quotes that starts at a position, and where it ends. */
export function quotedAt(source: string, start: number): Read {
  const quote = source.charAt(start);
  let text = "";
  let position = start + 1;
  while (position < source.length) {
    const character = source.charAt(position);
    position += 1;
    if (character === quote) {
      return { text, end: position };
    }
    require(character !== "\n" && character !== "\r", "newline in string literal");
    if (character === "\\") {
      const escaped = escapeAt(source, position);
      text += escaped.text;
      position = escaped.end;
    } else {
      text += character;
    }
  }
  throw new InvalidRule("unterminated string literal");
}

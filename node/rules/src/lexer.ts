import { require } from "./invalid.ts";
import { quotedAt } from "./quoted.ts";

/** The kinds of token the lexer gives. */
export const Tag = {
  name: "name",
  number: "number",
  string: "string",
  symbol: "symbol",
  end: "end",
} as const;
export type Tag = (typeof Tag)[keyof typeof Tag];

export interface Token {
  readonly tag: Tag;
  readonly text: string;
}

const PAIRS = new Set(["**", "<=", ">=", "==", "!="]);
const SINGLES = "()+-*/,<>.";
/** Java's Character.isWhitespace: the separators of Unicode except the non-breaking ones, and nine controls. */
const SEPARATOR = /^[\p{Zs}\p{Zl}\p{Zp}]$/u;
const NON_BREAKING = new Set(["\u00a0", "\u2007", "\u202f"]);
const CONTROLS = new Set(["\t", "\n", "\u000b", "\f", "\r", "\u001c", "\u001d", "\u001e", "\u001f"]);

export const isWhiteSpace = (character: string): boolean =>
  CONTROLS.has(character) || (SEPARATOR.test(character) && !NON_BREAKING.has(character));

export const isDigit = (character: string): boolean => character >= "0" && character <= "9";
export const isNameStart = (character: string): boolean =>
  character === "_" || (character >= "a" && character <= "z") || (character >= "A" && character <= "Z");

function digitsEndOf(source: string, start: number): number {
  let end = start;
  while (end < source.length && isDigit(source.charAt(end))) {
    end += 1;
  }
  return end;
}

/** A decimal literal: digits, and a point with digits after it. No sign, no exponent. */
function numberEndOf(source: string, start: number): number {
  const whole = digitsEndOf(source, start);
  const hasFraction = source.charAt(whole) === "." && isDigit(source.charAt(whole + 1));
  return hasFraction ? digitsEndOf(source, whole + 2) : whole;
}

function nameEndOf(source: string, start: number): number {
  let end = start + 1;
  while (end < source.length && (isNameStart(source.charAt(end)) || isDigit(source.charAt(end)))) {
    end += 1;
  }
  return end;
}

/** The token at a position and where the next one starts; quoted text is read by the caller. */
function tokenAt(source: string, start: number): { token: Token; end: number } {
  const character = source.charAt(start);
  if (isDigit(character)) {
    const end = numberEndOf(source, start);
    return { token: { tag: Tag.number, text: source.slice(start, end) }, end };
  }
  if (isNameStart(character)) {
    const end = nameEndOf(source, start);
    return { token: { tag: Tag.name, text: source.slice(start, end) }, end };
  }
  const pair = source.slice(start, start + 2);
  if (PAIRS.has(pair)) {
    return { token: { tag: Tag.symbol, text: pair }, end: start + 2 };
  }
  require(SINGLES.includes(character), `unexpected character '${character}'`);
  return { token: { tag: Tag.symbol, text: character }, end: start + 1 };
}

/** The lexer accepts decimal literals, names, quoted text and the punctuation of expressions only. */
export function tokensOf(source: string): readonly Token[] {
  const tokens: Token[] = [];
  let position = 0;
  while (position < source.length) {
    const character = source.charAt(position);
    if (isWhiteSpace(character)) {
      position += 1;
    } else if (character === "'" || character === '"') {
      const quoted = quotedAt(source, position);
      tokens.push({ tag: Tag.string, text: quoted.text });
      position = quoted.end;
    } else {
      const next = tokenAt(source, position);
      tokens.push(next.token);
      position = next.end;
    }
  }
  tokens.push({ tag: Tag.end, text: "" });
  return tokens;
}

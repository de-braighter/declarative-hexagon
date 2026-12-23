// Reads the text of an expression, `expression | format`, into its tree.
import { ExpressionKind, levelOf, NO_OPERATOR, type Expression } from "./expression.ts";
import { Format } from "./model.ts";

export type Parsed = { expression: Expression; format?: Format };
/** The tokens of a text and the place of the one that is read next. */
type Cursor = { readonly source: string; readonly tokens: readonly string[]; position: number };

const TOKEN = /'[^']*'|\d+(?:\.\d+)?|[\p{L}_][\p{L}\d_.]*|[<>=!]=|[-+*/()<>,|]|\S/gu;
const STARTS_A_NUMBER = /^\d/;
const STARTS_A_NAME = /^[\p{L}_]/u;
const QUOTE = "'";
const LOWEST_LEVEL = 1;
/** The bar and the name of the format after it. */
const FORMAT_TOKENS = 2;
const FORMATS: readonly string[] = Object.values(Format);
const isFormat = (name: string | undefined): name is Format =>
  name !== undefined && FORMATS.includes(name);

const next = (cursor: Cursor): string | undefined => cursor.tokens[cursor.position];
const refuse = (cursor: Cursor): never => {
  throw new Error(`expression "${cursor.source}": unexpected ${next(cursor) ?? "end"}`);
};
function take(cursor: Cursor, token: string): void {
  if (next(cursor) !== token) {
    refuse(cursor);
  }
  cursor.position += 1;
}

function readGroup(cursor: Cursor): Expression {
  const inner = readBinary(cursor, LOWEST_LEVEL);
  take(cursor, ")");
  return inner;
}

function readCall(cursor: Cursor, name: string): Expression {
  cursor.position += 1;
  const inputs = [readBinary(cursor, LOWEST_LEVEL)];
  while (next(cursor) === ",") {
    cursor.position += 1;
    inputs.push(readBinary(cursor, LOWEST_LEVEL));
  }
  take(cursor, ")");
  return { kind: ExpressionKind.call, name, inputs };
}

const negated = (expression: Expression): Expression => ({
  kind: ExpressionKind.binary,
  operator: "-",
  left: { kind: ExpressionKind.literal, value: 0 },
  right: expression,
});

/** A name is a path, or a call where a bracket follows it. */
function readName(cursor: Cursor, name: string): Expression {
  if (!STARTS_A_NAME.test(name)) {
    cursor.position -= 1;
    return refuse(cursor);
  }
  return next(cursor) === "(" ? readCall(cursor, name) : { kind: ExpressionKind.path, path: name };
}

function readPrimary(cursor: Cursor): Expression {
  const token = next(cursor);
  if (token === undefined) {
    return refuse(cursor);
  }
  cursor.position += 1;
  if (token === "(") {
    return readGroup(cursor);
  }
  if (token === "-") {
    return negated(readPrimary(cursor));
  }
  if (token.startsWith(QUOTE) && token.length > 1) {
    return { kind: ExpressionKind.literal, value: token.slice(1, -1) };
  }
  if (STARTS_A_NUMBER.test(token)) {
    return { kind: ExpressionKind.literal, value: Number(token) };
  }
  return readName(cursor, token);
}

/** Reads operators of at least the given level, so that `*` binds before `+` and `+` before `<`. */
function readBinary(cursor: Cursor, leastLevel: number): Expression {
  let left = readPrimary(cursor);
  for (;;) {
    const operator = next(cursor) ?? "";
    const level = levelOf(operator);
    if (level === NO_OPERATOR || level < leastLevel) {
      return left;
    }
    cursor.position += 1;
    const right = readBinary(cursor, level + 1);
    left = { kind: ExpressionKind.binary, operator, left, right };
  }
}

function readFormat(cursor: Cursor): Format | undefined {
  if (next(cursor) !== "|") {
    return undefined;
  }
  const name = cursor.tokens[cursor.position + 1];
  if (!isFormat(name)) {
    const allowed = FORMATS.join(", ");
    throw new Error(
      `expression "${cursor.source}": format "${name}" is unknown, allowed: ${allowed}`,
    );
  }
  cursor.position += FORMAT_TOKENS;
  return name;
}

/** Parses `expression | format`. */
export function parse(source: string): Parsed {
  const cursor: Cursor = { source, tokens: source.match(TOKEN) ?? [], position: 0 };
  const expression = readBinary(cursor, LOWEST_LEVEL);
  const format = readFormat(cursor);
  if (cursor.position < cursor.tokens.length) {
    refuse(cursor);
  }
  return format === undefined ? { expression } : { expression, format };
}

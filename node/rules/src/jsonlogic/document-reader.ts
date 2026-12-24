/**
 * Reads a JsonLogic document as Java's provider loads it: JSON in Gson's strict mode, at most 255 levels deep,
 * each object one operator with a count of arguments that it takes, and each number safe (JSONLOGIC.md §3.1).
 */
import { require } from "../invalid.ts";
import { isOperator, type LogicNode, NodeKind, NULL_NODE, takesCount } from "./logic-node.ts";
import { isSafeLiteral } from "./safe-numbers.ts";

/** Gson's default nesting limit: arrays and objects nest at most this deep. */
export const MAX_NESTING = 255;
const INVALID = "Invalid JsonLogic document";
const BYTE_ORDER_MARK = "\ufeff";
const WHITE_SPACE = new Set([" ", "\t", "\n", "\r"]);
const NUMBER = /-?(0|[1-9][0-9]*)(?:\.([0-9]+))?(?:[eE]([+-]?[0-9]+))?/y;
const LITERAL_END = /[^\s,:\]}[{"/\\;#=]/y;
const ESCAPE_UNIT = /^[0-9a-fA-F]{4}$/;
const ESCAPES: ReadonlyMap<string, string> = new Map([
  ['"', '"'],
  ["\\", "\\"],
  ["/", "/"],
  ["b", "\b"],
  ["f", "\f"],
  ["n", "\n"],
  ["r", "\r"],
  ["t", "\t"],
]);
const ESCAPE_DIGITS = 4;

class Reader {
  position = 0;
  readonly text: string;

  constructor(text: string) {
    this.text = text;
  }

  skipWhiteSpace(): void {
    while (WHITE_SPACE.has(this.text[this.position] ?? "")) {
      this.position += 1;
    }
  }

  peek(): string {
    this.skipWhiteSpace();
    return this.text[this.position] ?? "";
  }

  expect(sign: string): void {
    require(this.peek() === sign, INVALID);
    this.position += 1;
  }

  readsSign(sign: string): boolean {
    const isNext = this.peek() === sign;
    if (isNext) {
      this.position += 1;
    }
    return isNext;
  }
}

/** The document's tree, or `InvalidRule` where Java's provider refuses it at load. */
export function documentOf(text: string): LogicNode {
  // Gson skips a leading byte order mark, which Java's provider refuses by a message of its own.
  require(!text.startsWith(BYTE_ORDER_MARK), `${INVALID}: a byte order mark`);
  const reader = new Reader(text);
  const node = nodeOf(reader, 0);
  // Gson's strict reader refuses a second value by a syntax error, so Java's check of data after it never answers.
  require(reader.peek() === "", INVALID);
  return node;
}

function nodeOf(reader: Reader, depth: number): LogicNode {
  const sign = reader.peek();
  if (sign === "{") {
    return operationOf(reader, depth + 1);
  }
  if (sign === "[") {
    return { kind: NodeKind.array, items: itemsOf(reader, depth + 1) };
  }
  if (sign === '"') {
    return { kind: NodeKind.literal, value: textOf(reader) };
  }
  return { kind: NodeKind.literal, value: scalarOf(reader) };
}

function itemsOf(reader: Reader, depth: number): LogicNode[] {
  require(depth <= MAX_NESTING, INVALID);
  reader.expect("[");
  const items: LogicNode[] = [];
  if (reader.readsSign("]")) {
    return items;
  }
  do {
    items.push(nodeOf(reader, depth));
  } while (reader.readsSign(","));
  reader.expect("]");
  return items;
}

function operationOf(reader: Reader, depth: number): LogicNode {
  require(depth <= MAX_NESTING, INVALID);
  reader.expect("{");
  require(reader.peek() === '"', "Expected a JsonLogic operator");
  const operator = textOf(reader);
  require(isOperator(operator), `Unsupported JsonLogic operator: ${operator}`);
  reader.expect(":");
  const argument = nodeOf(reader, depth);
  const parts = argument.kind === NodeKind.array ? argument.items : [argument];
  require(takesCount(operator, parts.length), `Invalid argument count for JsonLogic operator: ${operator}`);
  require(reader.peek() !== ",", "JsonLogic operators must have exactly one key");
  reader.expect("}");
  if (operator === "var") {
    return { kind: NodeKind.variable, key: parts[0] ?? NULL_NODE, fallback: parts[1] ?? NULL_NODE };
  }
  return { kind: NodeKind.operation, operator, arguments: parts };
}

function textOf(reader: Reader): string {
  reader.expect('"');
  let text = "";
  for (;;) {
    const sign = reader.text[reader.position];
    require(sign !== undefined, INVALID);
    reader.position += 1;
    if (sign === '"') {
      return text;
    }
    text += sign === "\\" ? escapeOf(reader) : sign;
  }
}

function escapeOf(reader: Reader): string {
  const sign = reader.text[reader.position] ?? "";
  reader.position += 1;
  if (sign === "u") {
    const unit = reader.text.slice(reader.position, reader.position + ESCAPE_DIGITS);
    require(ESCAPE_UNIT.test(unit), INVALID);
    reader.position += ESCAPE_DIGITS;
    return String.fromCharCode(Number.parseInt(unit, 16));
  }
  const escaped = ESCAPES.get(sign);
  require(escaped !== undefined, INVALID);
  return escaped;
}

const KEYWORDS: ReadonlyMap<string, boolean | null> = new Map([
  ["true", true],
  ["false", false],
  ["null", null],
]);

function scalarOf(reader: Reader): number | boolean | null {
  for (const [word, value] of KEYWORDS) {
    if (reader.text.startsWith(word, reader.position) && endsLiteral(reader, reader.position + word.length)) {
      reader.position += word.length;
      return value;
    }
  }
  NUMBER.lastIndex = reader.position;
  const parts = NUMBER.exec(reader.text);
  require(parts !== null && endsLiteral(reader, NUMBER.lastIndex), INVALID);
  const [whole = "", fraction = "", exponent = "0"] = parts.slice(1);
  require(isSafeLiteral(whole, fraction, exponent), "JsonLogic number is outside its safe decimal boundary");
  reader.position = NUMBER.lastIndex;
  return Number(parts[0]);
}

/** Whether a literal ends here: Gson reads a run of other signs as one unquoted word, which strict mode refuses. */
function endsLiteral(reader: Reader, end: number): boolean {
  LITERAL_END.lastIndex = end;
  return !LITERAL_END.test(reader.text);
}

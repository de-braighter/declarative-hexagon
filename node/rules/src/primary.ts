import { callOf } from "./calls.ts";
import { descend, measure } from "./depth.ts";
import { type Expression, expressionOf, Operation } from "./expression.ts";
import { require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import { conditionalOf, type Parser } from "./parser.ts";
import { Kind, scalarType, type Type } from "./type.ts";

export const KEYWORDS: ReadonlySet<string> = new Set(["if", "else", "and", "or", "not", "true", "false"]);

const BOOLEAN_TYPE = scalarType(Kind.boolean);
const LITERALS: ReadonlyMap<Tag, { operation: Operation; type: Type }> = new Map([
  [Tag.number, { operation: Operation.number, type: scalarType(Kind.number) }],
  [Tag.string, { operation: Operation.string, type: scalarType(Kind.string) }],
]);

function literalOf(parser: Parser): Expression | null {
  const token = parser.cursor.peek();
  const literal = LITERALS.get(token.tag);
  if (literal !== undefined) {
    parser.cursor.next();
    return expressionOf(literal.operation, literal.type, token.text);
  }
  if (token.tag === Tag.name && (token.text === "true" || token.text === "false")) {
    parser.cursor.next();
    return expressionOf(Operation.boolean, BOOLEAN_TYPE, token.text);
  }
  return null;
}

function groupOf(parser: Parser): Expression {
  const child = descend(parser.depths, () => conditionalOf(parser));
  parser.cursor.expect(")");
  measure(parser.depths, parser.depths.last + 1);
  return child;
}

/** A name in scope. Inside a template's body, `x` has the depth of the call's argument (BOUNDS.md, W2). */
function nameOf(parser: Parser, name: string): Expression {
  const value = parser.names.get(name);
  require(value !== undefined, `unknown input or binding '${name}'`);
  parser.reads.set(name, (parser.reads.get(name) ?? 0) + 1);
  measure(parser.depths, parser.argumentDepth ?? 1);
  return value;
}

/** A literal, a name, a call or an expression in parentheses. */
export function primaryOf(parser: Parser): Expression {
  if (parser.cursor.take("(")) {
    return groupOf(parser);
  }
  const literal = literalOf(parser);
  if (literal !== null) {
    measure(parser.depths, 1);
    return literal;
  }
  const token = parser.cursor.next();
  require(token.tag === Tag.name, "expected an expression");
  return parser.cursor.take("(") ? callOf(parser, token.text) : nameOf(parser, token.text);
}

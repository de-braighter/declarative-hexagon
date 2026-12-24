import { descend, measure } from "./depth.ts";
import { type Expression, expressionOf, Operation } from "./expression.ts";
import { require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import type { Parser } from "./parser.ts";
import { KEYWORDS, primaryOf } from "./primary.ts";
import { isNumeric, Kind, scalarType } from "./type.ts";

const NUMBER_TYPE = scalarType(Kind.number);

export function arithmeticOf(operation: Operation, left: Expression, right: Expression): Expression {
  require(isNumeric(left.type) && isNumeric(right.type), "expected numbers");
  return expressionOf(operation, NUMBER_TYPE, null, left, right);
}

function binaryChainOf(
  parser: Parser,
  symbols: readonly string[],
  operandOf: (parser: Parser) => Expression,
) {
  let left = operandOf(parser);
  let depth = parser.depths.last;
  while (symbols.some((symbol) => parser.cursor.isAt(symbol))) {
    // The loop takes the token only when it is one of the symbols, each a member of Operation.
    const operation = parser.cursor.next().text as Operation;
    left = arithmeticOf(operation, left, operandOf(parser));
    depth = 1 + Math.max(depth, parser.depths.last);
    measure(parser.depths, depth);
  }
  return left;
}

export const additionOf = (parser: Parser): Expression => binaryChainOf(parser, ["+", "-"], multiplicationOf);
const multiplicationOf = (parser: Parser): Expression => binaryChainOf(parser, ["*", "/"], signedOf);

export function signedOf(parser: Parser): Expression {
  const isNegative = parser.cursor.isAt("-");
  if (!parser.cursor.take("-") && !parser.cursor.take("+")) {
    return powerOf(parser);
  }
  const value = descend(parser.depths, () => signedOf(parser));
  require(isNumeric(value.type), "expected a number");
  measure(parser.depths, parser.depths.last + 1);
  return isNegative ? expressionOf(Operation.negate, NUMBER_TYPE, null, value) : value;
}

function powerOf(parser: Parser): Expression {
  const base = fieldOf(parser);
  if (!parser.cursor.take("**")) {
    return base;
  }
  const baseDepth = parser.depths.last;
  const exponent = descend(parser.depths, () => signedOf(parser));
  measure(parser.depths, 1 + Math.max(baseDepth, parser.depths.last));
  return arithmeticOf(Operation.power, base, exponent);
}

function fieldOf(parser: Parser): Expression {
  let owner = primaryOf(parser);
  while (parser.cursor.take(".")) {
    const field = parser.cursor.next();
    require(field.tag === Tag.name && !KEYWORDS.has(field.text), "expected a field name");
    require(owner.type.kind === Kind.object, "expected an object");
    const type = owner.type.fields.get(field.text);
    require(type !== undefined, `unknown field '${field.text}'`);
    owner = expressionOf(Operation.field, type, field.text, owner);
    measure(parser.depths, parser.depths.last + 1);
  }
  return owner;
}

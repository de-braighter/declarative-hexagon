import { branchTypeOf } from "./branches.ts";
import { callOf } from "./calls.ts";
import { Cursor } from "./cursor.ts";
import { type Expression, expressionOf, Operation } from "./expression.ts";
import { InvalidRule, require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import { hasSameShape, isNumeric, isScalar, Kind, scalarType, type Type } from "./type.ts";

/** The names in reach of an expression, and the templates it may call. */
export interface Scope {
  readonly names: ReadonlyMap<string, Expression>;
  readonly templates: ReadonlyMap<string, string>;
}

export interface Parser extends Scope {
  readonly cursor: Cursor;
}

const COMPARISONS: ReadonlySet<string> = new Set(["<", "<=", ">", ">=", "==", "!="]);
const NUMBER_TYPE = scalarType(Kind.number);
const BOOLEAN_TYPE = scalarType(Kind.boolean);
const STRING_TYPE = scalarType(Kind.string);

/** Parses and type checks one expression over the names and templates in scope. */
export function parse(text: string, scope: Scope): Expression {
  try {
    const parser: Parser = { ...scope, cursor: new Cursor(text) };
    const value = conditionalOf(parser);
    require(parser.cursor.isAtEnd(), `unexpected token '${parser.cursor.peek().text}'`);
    return value;
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new InvalidRule(`invalid expression '${text}': ${failure.message}`);
    }
    throw failure;
  }
}

export function conditionalOf(parser: Parser): Expression {
  const yes = disjunctionOf(parser);
  if (!parser.cursor.take("if")) {
    return yes;
  }
  const test = disjunctionOf(parser);
  parser.cursor.expect("else");
  const no = conditionalOf(parser);
  require(test.type.kind === Kind.boolean &&
    hasSameShape(yes.type, no.type), "incompatible conditional branches");
  return expressionOf(Operation.conditional, branchTypeOf(yes.type, no.type), null, test, yes, no);
}

function booleanPairOf(operation: Operation, left: Expression, right: Expression): Expression {
  require(left.type.kind === Kind.boolean &&
    right.type.kind === Kind.boolean, `${operation} requires booleans`);
  return expressionOf(operation, BOOLEAN_TYPE, null, left, right);
}

function disjunctionOf(parser: Parser): Expression {
  let left = conjunctionOf(parser);
  while (parser.cursor.take("or")) {
    left = booleanPairOf(Operation.or, left, conjunctionOf(parser));
  }
  return left;
}

function conjunctionOf(parser: Parser): Expression {
  let left = negationOf(parser);
  while (parser.cursor.take("and")) {
    left = booleanPairOf(Operation.and, left, negationOf(parser));
  }
  return left;
}

function negationOf(parser: Parser): Expression {
  if (!parser.cursor.take("not")) {
    return comparisonOf(parser);
  }
  const argument = negationOf(parser);
  require(argument.type.kind === Kind.boolean, "not requires boolean");
  return expressionOf(Operation.not, BOOLEAN_TYPE, null, argument);
}

function checkLabel(typed: Expression, literal: Expression): void {
  if (literal.operation === Operation.string && typed.type.choices.length > 0) {
    const label = literal.token ?? "";
    require(typed.type.choices.includes(label), `invalid enumeration label '${label}'`);
  }
}

function comparisonOf(parser: Parser): Expression {
  const left = additionOf(parser);
  const token = parser.cursor.peek();
  if (token.tag !== Tag.symbol || !COMPARISONS.has(token.text)) {
    return left;
  }
  parser.cursor.next();
  const right = additionOf(parser);
  if (token.text === "==" || token.text === "!=") {
    require(hasSameShape(left.type, right.type) && isScalar(left.type), "invalid equality");
    checkLabel(left, right);
    checkLabel(right, left);
  } else {
    require(isNumeric(left.type) && isNumeric(right.type), "ordering requires numbers");
  }
  // The caller took this token only as one of the comparison symbols, each a member of Operation.
  return expressionOf(token.text as Operation, BOOLEAN_TYPE, null, left, right);
}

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
  while (symbols.some((symbol) => parser.cursor.isAt(symbol))) {
    // The loop takes the token only when it is one of the symbols, each a member of Operation.
    const operation = parser.cursor.next().text as Operation;
    left = arithmeticOf(operation, left, operandOf(parser));
  }
  return left;
}

const additionOf = (parser: Parser): Expression => binaryChainOf(parser, ["+", "-"], multiplicationOf);
const multiplicationOf = (parser: Parser): Expression => binaryChainOf(parser, ["*", "/"], signedOf);

export function signedOf(parser: Parser): Expression {
  const isNegative = parser.cursor.isAt("-");
  if (!parser.cursor.take("-") && !parser.cursor.take("+")) {
    return powerOf(parser);
  }
  const value = signedOf(parser);
  require(isNumeric(value.type), "expected a number");
  return isNegative ? expressionOf(Operation.negate, NUMBER_TYPE, null, value) : value;
}

function powerOf(parser: Parser): Expression {
  const base = fieldOf(parser);
  return parser.cursor.take("**") ? arithmeticOf(Operation.power, base, signedOf(parser)) : base;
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
  }
  return owner;
}

export const KEYWORDS: ReadonlySet<string> = new Set(["if", "else", "and", "or", "not", "true", "false"]);

const LITERALS: ReadonlyMap<Tag, { operation: Operation; type: Type }> = new Map([
  [Tag.number, { operation: Operation.number, type: NUMBER_TYPE }],
  [Tag.string, { operation: Operation.string, type: STRING_TYPE }],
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

function primaryOf(parser: Parser): Expression {
  if (parser.cursor.take("(")) {
    const child = conditionalOf(parser);
    parser.cursor.expect(")");
    return child;
  }
  const literal = literalOf(parser);
  if (literal !== null) {
    return literal;
  }
  const token = parser.cursor.next();
  require(token.tag === Tag.name, "expected an expression");
  if (parser.cursor.take("(")) {
    return callOf(parser, token.text);
  }
  const value = parser.names.get(token.text);
  require(value !== undefined, `unknown input or binding '${token.text}'`);
  return value;
}

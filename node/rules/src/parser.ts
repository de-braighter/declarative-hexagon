import { additionOf } from "./arithmetic.ts";
import { branchTypeOf } from "./branches.ts";
import { Cursor } from "./cursor.ts";
import { type Depths, descend, measure } from "./depth.ts";
import { type Expression, expressionOf, Operation } from "./expression.ts";
import { InvalidRule, require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import { hasSameShape, isNumeric, isScalar, Kind, scalarType } from "./type.ts";

/** The names in reach of an expression, and the templates it may call. */
export interface Scope {
  readonly names: ReadonlyMap<string, Expression>;
  readonly templates: ReadonlyMap<string, string>;
  /** Inside a template's body: the depth of the call's argument, which `x` stands for (BOUNDS.md, W2). */
  readonly argumentDepth?: number;
}

export interface Parser extends Scope {
  readonly cursor: Cursor;
  readonly depths: Depths;
  /** How often the text reads each name, so a call can tell a template that reads `x` more than once. */
  readonly reads: Map<string, number>;
}

/** An expression with the depth of its text and how often it reads each name. */
export interface Parsed {
  readonly expression: Expression;
  readonly depth: number;
  readonly reads: ReadonlyMap<string, number>;
}

const COMPARISONS: ReadonlySet<string> = new Set(["<", "<=", ">", ">=", "==", "!="]);
const BOOLEAN_TYPE = scalarType(Kind.boolean);

/** Parses and type checks one expression over the names and templates in scope, from a nesting already reached. */
export function parsedOf(text: string, scope: Scope, nesting = 0): Parsed {
  try {
    const parser: Parser = {
      ...scope,
      cursor: new Cursor(text),
      depths: { nesting, last: 0 },
      reads: new Map(),
    };
    const expression = conditionalOf(parser);
    require(parser.cursor.isAtEnd(), `unexpected token '${parser.cursor.peek().text}'`);
    return { expression, depth: parser.depths.last, reads: parser.reads };
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new InvalidRule(`invalid expression '${text}': ${failure.message}`);
    }
    throw failure;
  }
}

export const parse = (text: string, scope: Scope): Expression => parsedOf(text, scope).expression;

export function conditionalOf(parser: Parser): Expression {
  const yes = disjunctionOf(parser);
  if (!parser.cursor.take("if")) {
    return yes;
  }
  const yesDepth = parser.depths.last;
  const test = disjunctionOf(parser);
  const testDepth = parser.depths.last;
  parser.cursor.expect("else");
  const no = descend(parser.depths, () => conditionalOf(parser));
  measure(parser.depths, 1 + Math.max(yesDepth, testDepth, parser.depths.last));
  require(test.type.kind === Kind.boolean &&
    hasSameShape(yes.type, no.type), "incompatible conditional branches");
  return expressionOf(Operation.conditional, branchTypeOf(yes.type, no.type), null, test, yes, no);
}

function booleanPairOf(operation: Operation, left: Expression, right: Expression): Expression {
  require(left.type.kind === Kind.boolean &&
    right.type.kind === Kind.boolean, `${operation} requires booleans`);
  return expressionOf(operation, BOOLEAN_TYPE, null, left, right);
}

function booleanChainOf(
  parser: Parser,
  symbol: string,
  operation: Operation,
  operandOf: (parser: Parser) => Expression,
) {
  let left = operandOf(parser);
  let depth = parser.depths.last;
  while (parser.cursor.take(symbol)) {
    left = booleanPairOf(operation, left, operandOf(parser));
    depth = 1 + Math.max(depth, parser.depths.last);
    measure(parser.depths, depth);
  }
  return left;
}

const disjunctionOf = (parser: Parser): Expression =>
  booleanChainOf(parser, "or", Operation.or, conjunctionOf);
const conjunctionOf = (parser: Parser): Expression =>
  booleanChainOf(parser, "and", Operation.and, negationOf);

function negationOf(parser: Parser): Expression {
  if (!parser.cursor.take("not")) {
    return comparisonOf(parser);
  }
  const argument = descend(parser.depths, () => negationOf(parser));
  require(argument.type.kind === Kind.boolean, "not requires boolean");
  measure(parser.depths, parser.depths.last + 1);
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
  const leftDepth = parser.depths.last;
  parser.cursor.next();
  const right = additionOf(parser);
  measure(parser.depths, 1 + Math.max(leftDepth, parser.depths.last));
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

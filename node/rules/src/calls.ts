import { descend, measure } from "./depth.ts";
import { type Expression, expressionOf, Operation, referenceOf } from "./expression.ts";
import { require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import { conditionalOf, type Parser, parsedOf } from "./parser.ts";
import { MAX_DECIMAL_PLACES, RoundingMode } from "./rational.ts";
import { hasSameShape, isNumeric, Kind, scalarType } from "./type.ts";

const NUMBER_TYPE = scalarType(Kind.number);
const BOOLEAN_TYPE = scalarType(Kind.boolean);
const STRING_TYPE = scalarType(Kind.string);
const PLACES = /^[0-9]+$/;
const MODES: ReadonlySet<string> = new Set(Object.values(RoundingMode));
const NO_TEMPLATES: ReadonlyMap<string, string> = new Map();
const ARGUMENT = "x";

function placesOf(parser: Parser): number {
  const places = parser.cursor.next();
  const message = `expected 0 to ${MAX_DECIMAL_PLACES} decimal places`;
  require(places.tag === Tag.number && PLACES.test(places.text), message);
  const digits = Number(places.text);
  require(digits <= MAX_DECIMAL_PLACES, message);
  return digits;
}

/** An argument of a call, one level down; the call is one level deeper than its deepest argument. */
function argumentOf(parser: Parser): Expression {
  return descend(parser.depths, () => conditionalOf(parser));
}

function roundingOf(parser: Parser): Expression {
  const value = argumentOf(parser);
  const depth = parser.depths.last + 1;
  require(isNumeric(value.type), "round requires a number");
  parser.cursor.expect(",");
  const places = placesOf(parser);
  parser.cursor.expect(",");
  const mode = parser.cursor.next();
  require(mode.tag === Tag.name && MODES.has(mode.text), "expected HALF_UP or HALF_EVEN");
  parser.cursor.expect(")");
  measure(parser.depths, depth);
  const placesExpression = expressionOf(Operation.number, NUMBER_TYPE, `${places}`);
  const modeExpression = expressionOf(Operation.string, STRING_TYPE, mode.text);
  return expressionOf(Operation.round, NUMBER_TYPE, null, value, placesExpression, modeExpression);
}

function appendOf(parser: Parser, list: Expression): Expression {
  const listDepth = parser.depths.last;
  parser.cursor.expect(",");
  const item = argumentOf(parser);
  parser.cursor.expect(")");
  measure(parser.depths, 1 + Math.max(listDepth, parser.depths.last));
  const element = list.type.item;
  require(list.type.kind === Kind.array &&
    element !== null &&
    hasSameShape(element, item.type), "incompatible element");
  return expressionOf(Operation.append, list.type, null, list, item);
}

const DATE_OPERATIONS: ReadonlySet<string> = new Set([Operation.daysBetween, Operation.plusDays]);

/** The days from a date to another, or the date some days after one. */
function dateCallOf(parser: Parser, name: string, date: Expression): Expression {
  const dateDepth = parser.depths.last;
  parser.cursor.expect(",");
  const other = argumentOf(parser);
  parser.cursor.expect(")");
  measure(parser.depths, 1 + Math.max(dateDepth, parser.depths.last));
  require(date.type.kind === Kind.string, "expected a date");
  if (name === Operation.daysBetween) {
    require(other.type.kind === Kind.string, "expected a date");
    return expressionOf(Operation.daysBetween, NUMBER_TYPE, null, date, other);
  }
  require(isNumeric(other.type), "expected a number of days");
  return expressionOf(Operation.plusDays, STRING_TYPE, null, date, other);
}

/** `has` or `isNull` of a field; of a template call whose body is a field, inside the body. */
function presenceOf(operation: Operation, argument: Expression): Expression {
  const [owner, body] = argument.arguments;
  if (argument.operation === Operation.template && owner !== undefined && body !== undefined) {
    return expressionOf(Operation.template, BOOLEAN_TYPE, argument.token, owner, presenceOf(operation, body));
  }
  require(argument.operation === Operation.field && owner !== undefined, "expected a field");
  return expressionOf(operation, BOOLEAN_TYPE, argument.token, owner);
}

/**
 * A call of a template. A body that reads `x` once at most is written out with the argument in place of `x`,
 * as before; a body that reads it more often reads one evaluation of it (BOUNDS.md, W3).
 */
function templateOf(parser: Parser, name: string, argument: Expression): Expression {
  const template = parser.templates.get(name);
  require(template !== undefined, `unknown template or operation '${name}'`);
  const argumentDepth = parser.depths.last;
  const nesting = parser.depths.nesting + 1;
  // A template sees only its own argument. It cannot call another template.
  const read = (value: Expression) =>
    parsedOf(
      template,
      { names: new Map([[ARGUMENT, value]]), templates: NO_TEMPLATES, argumentDepth },
      nesting,
    );
  const [evaluated, standIn] = splitOf(argument);
  const once = read(standIn);
  measure(parser.depths, 1 + Math.max(argumentDepth, once.depth));
  if ((once.reads.get(ARGUMENT) ?? 0) <= 1) {
    return read(argument).expression;
  }
  return expressionOf(Operation.template, once.expression.type, name, evaluated, once.expression);
}

/**
 * What a template node evaluates once, and what stands for `x` in its body. A field keeps its last step
 * in the body, so `has(x)` and `isNull(x)` still see a field there.
 */
function splitOf(argument: Expression): [Expression, Expression] {
  const [owner] = argument.arguments;
  if (argument.operation !== Operation.field || owner === undefined) {
    return [argument, referenceOf(ARGUMENT, argument.type)];
  }
  return [
    owner,
    expressionOf(Operation.field, argument.type, argument.token, referenceOf(ARGUMENT, owner.type)),
  ];
}

/** A call of a built-in operation or a template, after its name and the opening parenthesis. */
export function callOf(parser: Parser, name: string): Expression {
  if (name === Operation.round) {
    return roundingOf(parser);
  }
  const argument = argumentOf(parser);
  if (name === Operation.append) {
    return appendOf(parser, argument);
  }
  // A template of this name came first, from a time before the operation.
  if (DATE_OPERATIONS.has(name) && !parser.templates.has(name)) {
    return dateCallOf(parser, name, argument);
  }
  parser.cursor.expect(")");
  if (name === Operation.has || name === Operation.isNull) {
    measure(parser.depths, parser.depths.last + 1);
    return presenceOf(name, argument);
  }
  if (name === Operation.utf16Length) {
    measure(parser.depths, parser.depths.last + 1);
    require(argument.type.kind === Kind.string, "expected text");
    return expressionOf(Operation.utf16Length, NUMBER_TYPE, null, argument);
  }
  return templateOf(parser, name, argument);
}

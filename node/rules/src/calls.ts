import { type Expression, expressionOf, Operation } from "./expression.ts";
import { require } from "./invalid.ts";
import { Tag } from "./lexer.ts";
import { conditionalOf, type Parser, parse } from "./parser.ts";
import { MAX_DECIMAL_PLACES, RoundingMode } from "./rational.ts";
import { hasSameShape, isNumeric, Kind, scalarType } from "./type.ts";

const NUMBER_TYPE = scalarType(Kind.number);
const BOOLEAN_TYPE = scalarType(Kind.boolean);
const STRING_TYPE = scalarType(Kind.string);
const PLACES = /^[0-9]+$/;
const MODES: ReadonlySet<string> = new Set(Object.values(RoundingMode));
const NO_TEMPLATES: ReadonlyMap<string, string> = new Map();

function placesOf(parser: Parser): number {
  const places = parser.cursor.next();
  const message = `expected 0 to ${MAX_DECIMAL_PLACES} decimal places`;
  require(places.tag === Tag.number && PLACES.test(places.text), message);
  const digits = Number(places.text);
  require(digits <= MAX_DECIMAL_PLACES, message);
  return digits;
}

function roundingOf(parser: Parser): Expression {
  const value = conditionalOf(parser);
  require(isNumeric(value.type), "round requires a number");
  parser.cursor.expect(",");
  const places = placesOf(parser);
  parser.cursor.expect(",");
  const mode = parser.cursor.next();
  require(mode.tag === Tag.name && MODES.has(mode.text), "expected HALF_UP or HALF_EVEN");
  parser.cursor.expect(")");
  const placesExpression = expressionOf(Operation.number, NUMBER_TYPE, `${places}`);
  const modeExpression = expressionOf(Operation.string, STRING_TYPE, mode.text);
  return expressionOf(Operation.round, NUMBER_TYPE, null, value, placesExpression, modeExpression);
}

function appendOf(parser: Parser, list: Expression): Expression {
  parser.cursor.expect(",");
  const item = conditionalOf(parser);
  parser.cursor.expect(")");
  const element = list.type.item;
  require(list.type.kind === Kind.array &&
    element !== null &&
    hasSameShape(element, item.type), "incompatible element");
  return expressionOf(Operation.append, list.type, null, list, item);
}

function presenceOf(operation: Operation, argument: Expression): Expression {
  const owner = argument.arguments[0];
  require(argument.operation === Operation.field && owner !== undefined, "expected a field");
  return expressionOf(operation, BOOLEAN_TYPE, argument.token, owner);
}

function templateOf(parser: Parser, name: string, argument: Expression): Expression {
  const template = parser.templates.get(name);
  require(template !== undefined, `unknown template or operation '${name}'`);
  // A template sees only its own argument. It cannot call another template.
  return parse(template, { names: new Map([["x", argument]]), templates: NO_TEMPLATES });
}

/** A call of a built-in operation or a template, after its name and the opening parenthesis. */
export function callOf(parser: Parser, name: string): Expression {
  if (name === Operation.round) {
    return roundingOf(parser);
  }
  const argument = conditionalOf(parser);
  if (name === Operation.append) {
    return appendOf(parser, argument);
  }
  parser.cursor.expect(")");
  if (name === Operation.has || name === Operation.isNull) {
    return presenceOf(name, argument);
  }
  if (name === Operation.utf16Length) {
    require(argument.type.kind === Kind.string, "expected text");
    return expressionOf(Operation.utf16Length, NUMBER_TYPE, null, argument);
  }
  return templateOf(parser, name, argument);
}

import { type Expression, Operation } from "./expression.ts";
import { require } from "./invalid.ts";
import { apply, fieldOf } from "./operations.ts";
import { boundedIntegerOf, MAX_REPETITIONS, Rational } from "./rational.ts";
import { booleanOf, isList, rationalOf, type Value } from "./value.ts";

/** The argument of a template call: evaluated at most once, and only when the body reads it (BOUNDS.md, W3). */
class Argument {
  private readonly expression: Expression;
  private readonly bindings: Bindings;
  private value: Value = null;
  private isEvaluated = false;

  constructor(expression: Expression, bindings: Bindings) {
    this.expression = expression;
    this.bindings = bindings;
  }

  valueOf(): Value {
    if (!this.isEvaluated) {
      this.value = evaluate(this.expression, this.bindings);
      this.isEvaluated = true;
    }
    return this.value;
  }
}

export type Bindings = ReadonlyMap<string, Value | Argument>;

const operandAt = (expression: Expression, position: number): Expression => {
  const operand = expression.arguments[position];
  require(operand !== undefined, `missing operand of ${expression.operation}`);
  return operand;
};

function referenceOf(expression: Expression, bindings: Bindings): Value {
  const name = expression.token ?? "";
  require(bindings.has(name), `undefined reference ${name}`);
  const bound = bindings.get(name) ?? null;
  return bound instanceof Argument ? bound.valueOf() : bound;
}

const templateOf = (expression: Expression, bindings: Bindings): Value =>
  evaluate(operandAt(expression, 1), new Map([["x", new Argument(operandAt(expression, 0), bindings)]]));

function recordOf(expression: Expression, bindings: Bindings): Value {
  return new Map([...expression.fields].map(([name, field]) => [name, evaluate(field, bindings)]));
}

function foldOf(expression: Expression, bindings: Bindings): Value {
  const source = evaluate(operandAt(expression, 0), bindings);
  const step = operandAt(expression, 2);
  let accumulator = evaluate(operandAt(expression, 1), bindings);
  const local = new Map(bindings);
  const advance = (item: Value | undefined): void => {
    local.set("acc", accumulator);
    if (item !== undefined) {
      local.set("item", item);
    }
    accumulator = evaluate(step, local);
  };
  if (isList(source)) {
    source.forEach(advance);
  } else {
    const count = boundedIntegerOf(rationalOf(source), 0, MAX_REPETITIONS, "invalid fold count");
    Array.from({ length: count }, () => advance(undefined));
  }
  return accumulator;
}

const conditionalOf = (expression: Expression, bindings: Bindings): Value =>
  evaluate(operandAt(expression, booleanOf(evaluate(operandAt(expression, 0), bindings)) ? 1 : 2), bindings);

const andOf = (expression: Expression, bindings: Bindings): Value =>
  booleanOf(evaluate(operandAt(expression, 0), bindings)) &&
  booleanOf(evaluate(operandAt(expression, 1), bindings));

const orOf = (expression: Expression, bindings: Bindings): Value =>
  booleanOf(evaluate(operandAt(expression, 0), bindings)) ||
  booleanOf(evaluate(operandAt(expression, 1), bindings));

const fieldValueOf = (expression: Expression, bindings: Bindings): Value =>
  fieldOf(expression.operation, evaluate(operandAt(expression, 0), bindings), expression.token ?? "");

type Evaluate = (expression: Expression, bindings: Bindings) => Value;

/** The operations that decide themselves which operands they evaluate. */
const SPECIAL: ReadonlyMap<string, Evaluate> = new Map<string, Evaluate>([
  [Operation.number, (expression) => Rational.parse(expression.token ?? "")],
  [Operation.string, (expression) => expression.token ?? ""],
  [Operation.boolean, (expression) => expression.token === "true"],
  [Operation.empty, () => Object.freeze([])],
  [Operation.reference, referenceOf],
  [Operation.field, fieldValueOf],
  [Operation.has, fieldValueOf],
  [Operation.isNull, fieldValueOf],
  [Operation.conditional, conditionalOf],
  [Operation.and, andOf],
  [Operation.or, orOf],
  [Operation.record, recordOf],
  [Operation.fold, foldOf],
  [Operation.template, templateOf],
]);

/** The value of a checked expression over its bindings. */
export function evaluate(expression: Expression, bindings: Bindings): Value {
  const special = SPECIAL.get(expression.operation);
  if (special !== undefined) {
    return special(expression, bindings);
  }
  return apply(
    expression.operation,
    expression.arguments.map((operand) => evaluate(operand, bindings)),
  );
}

/** The library's `MathExpression` and `NumericComparisonExpression`, on doubles as Java computes them. */
import { fail, type Operation, ofValues } from "./evaluation.ts";
import { javaDoubleOf } from "./java-numbers.ts";
import { isLogicList, type LogicValue } from "./java-values.ts";
import { Operator } from "./logic-node.ts";

type Reducer = (accumulator: number, value: number) => number;

/** A value as a math operand: a number, or a text that `Double.parseDouble` reads; otherwise none. */
function operandOf(value: LogicValue): number | undefined {
  if (typeof value === "number") {
    return value;
  }
  return typeof value === "string" ? javaDoubleOf(value) : undefined;
}

/** `+` and `*` read the first item of a list, and of its first item, until they meet no list. */
function firstOf(value: LogicValue): LogicValue {
  let current = value;
  while (isLogicList(current)) {
    current = current.length > 0 ? (current[0] ?? null) : fail("Index 0 out of bounds for length 0");
  }
  return current;
}

const UNLIMITED = 0;
const TWO_ARGUMENTS = 2;

function mathOf(operator: Operator, reducer: Reducer, limit: number): Operation {
  const readsFirst = operator === Operator.add || operator === Operator.multiply;
  return ofValues((values) => {
    if (values.length === 0) {
      return null;
    }
    const operands: number[] = [];
    for (const value of values) {
      const operand = operandOf(readsFirst ? firstOf(value) : value);
      if (operand === undefined) {
        return null;
      }
      operands.push(operand);
    }
    return reducedOf(operator, operands, reducer, limit);
  });
}

function reducedOf(
  operator: Operator,
  operands: readonly number[],
  reducer: Reducer,
  limit: number,
): number | null {
  const [first = 0] = operands;
  if (operands.length === 1 && operator === Operator.subtract) {
    return -first;
  }
  if (operands.length === 1 && operator === Operator.divide) {
    return null;
  }
  let accumulator = first;
  for (
    let position = 1;
    position < operands.length && (position < limit || limit === UNLIMITED);
    position += 1
  ) {
    accumulator = reducer(accumulator, operands[position] ?? 0);
  }
  return accumulator;
}

type Comparison = (left: number, right: number) => boolean;
const BETWEEN = 3;

function comparisonOf(operator: Operator, compares: Comparison): Operation {
  return ofValues((values) => {
    const count = Math.min(values.length, BETWEEN);
    if (count < TWO_ARGUMENTS) {
      return fail(`'${operator}' requires at least 2 arguments`);
    }
    const operands: number[] = [];
    for (const value of values.slice(0, count)) {
      const operand = operandOf(value);
      if (operand === undefined) {
        return false;
      }
      operands.push(operand);
    }
    const [left = 0, middle = 0, right = 0] = operands;
    return values.length >= BETWEEN
      ? compares(left, middle) && compares(middle, right)
      : compares(left, middle);
  });
}

export const arithmeticOperations: ReadonlyMap<Operator, Operation> = new Map([
  [Operator.add, mathOf(Operator.add, (left, right) => left + right, UNLIMITED)],
  [Operator.subtract, mathOf(Operator.subtract, (left, right) => left - right, TWO_ARGUMENTS)],
  [Operator.multiply, mathOf(Operator.multiply, (left, right) => left * right, UNLIMITED)],
  [Operator.divide, mathOf(Operator.divide, (left, right) => left / right, TWO_ARGUMENTS)],
  [Operator.remainder, mathOf(Operator.remainder, (left, right) => left % right, TWO_ARGUMENTS)],
  [Operator.minimum, mathOf(Operator.minimum, Math.min, UNLIMITED)],
  [Operator.maximum, mathOf(Operator.maximum, Math.max, UNLIMITED)],
  [Operator.greater, comparisonOf(Operator.greater, (left, right) => left > right)],
  [Operator.greaterOrEqual, comparisonOf(Operator.greaterOrEqual, (left, right) => left >= right)],
  [Operator.less, comparisonOf(Operator.less, (left, right) => left < right)],
  [Operator.lessOrEqual, comparisonOf(Operator.lessOrEqual, (left, right) => left <= right)],
]);

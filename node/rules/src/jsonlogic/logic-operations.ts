/** The library's equality, negation, `and`, `or` and `if`, as its expressions decide them. */
import { type Evaluate, fail, type Operation, ofValues } from "./evaluation.ts";
import { javaDoubleOf, javaTrimOf } from "./java-numbers.ts";
import { isJavaEqual, isTruthy, type LogicValue } from "./java-values.ts";
import { type LogicNode, Operator } from "./logic-node.ts";

const PAIR = 2;

function pairOf(values: readonly LogicValue[]): readonly [LogicValue, LogicValue] {
  if (values.length !== PAIR) {
    return fail("equality expressions expect exactly 2 arguments");
  }
  return [values[0] ?? null, values[1] ?? null];
}

/** A number against a text, as the library compares them: the trimmed text read by Java, an empty one as 0. */
function equalsText(number: number, text: string): boolean {
  const read = javaDoubleOf(javaTrimOf(text) === "" ? "0" : text);
  return read !== undefined && read === number;
}

const equalsBoolean = (number: number, truth: boolean): boolean => number === (truth ? 1 : 0);

/** The library's `==` for a number on one side; undefined when the other side is no scalar it knows. */
function looseNumberOf(number: number, other: LogicValue): boolean | undefined {
  if (typeof other === "number") {
    return Object.is(number, other);
  }
  if (typeof other === "string") {
    return equalsText(number, other);
  }
  return typeof other === "boolean" ? equalsBoolean(number, other) : undefined;
}

function looseTextOf(text: string, other: LogicValue): boolean | undefined {
  if (typeof other === "string") {
    return text === other;
  }
  if (typeof other === "number") {
    return equalsText(other, text);
  }
  return typeof other === "boolean" ? isTruthy(text) === other : undefined;
}

function looseBooleanOf(truth: boolean, other: LogicValue): boolean | undefined {
  if (typeof other === "boolean") {
    return truth === other;
  }
  if (typeof other === "number") {
    return equalsBoolean(other, truth);
  }
  return typeof other === "string" ? isTruthy(other) === truth : undefined;
}

function scalarEqualityOf(left: LogicValue, right: LogicValue): boolean | undefined {
  if (typeof left === "number") {
    return looseNumberOf(left, right);
  }
  if (typeof left === "string") {
    return looseTextOf(left, right);
  }
  return typeof left === "boolean" ? looseBooleanOf(left, right) : undefined;
}

/** The library's `EqualityExpression`; two values it has no rule for are equal when both are false. */
export function isLooselyEqual(values: readonly LogicValue[]): boolean {
  const [left, right] = pairOf(values);
  if (left === null || right === null) {
    return left === right;
  }
  return scalarEqualityOf(left, right) ?? (!isTruthy(left) && !isTruthy(right));
}

/** The library's `StrictEqualityExpression`: numbers by value, everything else by Java's `equals`. */
export function isStrictlyEqual(values: readonly LogicValue[]): boolean {
  const [left, right] = pairOf(values);
  if (typeof left === "number" && typeof right === "number") {
    return left === right;
  }
  // Java's `left == right` first holds two nulls equal; `equals` then decides every other pair.
  return isJavaEqual(left, right);
}

/** `and` answers the first false value, `or` the first true one; each answers its last value otherwise. */
function junctionOf(operator: Operator, stopsAt: boolean): Operation {
  return (evaluate, parts, data) => {
    if (parts.length < 1) {
      return fail(`${operator} operator expects at least 1 argument`);
    }
    let result: LogicValue = null;
    for (const part of parts) {
      result = evaluate(part, data);
      if (isTruthy(result) === stopsAt) {
        return result;
      }
    }
    return result;
  };
}

/** The library's `if` and `?:`: pairs of a condition and its branch, then an optional last branch. */
function conditionOf(evaluate: Evaluate, parts: readonly LogicNode[], data: LogicValue): LogicValue {
  const [first, second] = parts;
  if (first === undefined) {
    return null;
  }
  if (second === undefined) {
    return evaluate(first, data);
  }
  for (let position = 0; position < parts.length - 1; position += PAIR) {
    const condition = parts[position];
    const branch = parts[position + 1];
    if (condition !== undefined && branch !== undefined && isTruthy(evaluate(condition, data))) {
      return evaluate(branch, data);
    }
  }
  const last = parts[parts.length - 1];
  return parts.length % PAIR === 0 || last === undefined ? null : evaluate(last, data);
}

const truthOf = (values: readonly LogicValue[]): boolean => values.length > 0 && isTruthy(values[0] ?? null);

export const logicOperations: ReadonlyMap<Operator, Operation> = new Map([
  [Operator.equal, ofValues(isLooselyEqual)],
  [Operator.unequal, ofValues((values) => !isLooselyEqual(values))],
  [Operator.strictlyEqual, ofValues(isStrictlyEqual)],
  [Operator.strictlyUnequal, ofValues((values) => !isStrictlyEqual(values))],
  [Operator.not, ofValues((values) => !truthOf(values))],
  [Operator.truth, ofValues(truthOf)],
  [Operator.and, junctionOf(Operator.and, false)],
  [Operator.or, junctionOf(Operator.or, true)],
  [Operator.condition, conditionOf],
  [Operator.ternary, conditionOf],
]);

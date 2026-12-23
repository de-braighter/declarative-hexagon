// Evaluates an expression over the data of a scope.
import {
  ExpressionKind,
  isComparison,
  textOf,
  type Binary,
  type Call,
  type Expression,
  type Scope,
} from "./expression.ts";
import { rounded } from "./rounding.ts";
import { isObject, type Entries } from "./record.ts";

const MOST_DIGITS = 10;
type Ordered = string | number;
const ORDERING_BY_OPERATOR: Record<string, (left: Ordered, right: Ordered) => boolean> = {
  "<": (left, right) => left < right,
  ">": (left, right) => left > right,
  "<=": (left, right) => left <= right,
  ">=": (left, right) => left >= right,
};
const ARITHMETIC_BY_OPERATOR: Record<string, (left: number, right: number) => number> = {
  "+": (left, right) => left + right,
  "-": (left, right) => left - right,
  "*": (left, right) => left * right,
  "/": (left, right) => left / right,
};

const refuseAsAbsent = (path: string): never => {
  throw new Error(`"${path}" is not in the data`);
};

/**
 * The nearest scope that holds the first name of a path, so a row reads what stands around it too.
 */
function holderOf(name: string, scope: Scope): Scope | undefined {
  let holder: Scope | undefined = scope;
  while (holder && !Object.hasOwn(holder.values, name)) {
    holder = holder.parent;
  }
  return holder;
}

function lookup(path: string, scope: Scope): unknown {
  if (scope.shown?.has(path)) {
    return scope.shown.get(path);
  }
  const [head = "", ...members] = path.split(".");
  const holder = holderOf(head, scope) ?? refuseAsAbsent(path);
  const memberOf = (value: unknown, name: string): unknown =>
    isObject(value) && Object.hasOwn(value, name) ? value[name] : refuseAsAbsent(path);
  // No value is one thing, whether the data writes null or leaves the member empty.
  return members.reduce(memberOf, holder.values[head]) ?? undefined;
}

function numberOf(value: unknown, expression: Expression): number {
  if (typeof value !== "number") {
    throw new Error(`"${textOf(expression)}" is not a number: ${JSON.stringify(value)}`);
  }
  return value;
}

function digitsOf(value: unknown, expression: Expression): number {
  if (typeof value !== "number" || !Number.isInteger(value) || value < 0 || value > MOST_DIGITS) {
    const found = JSON.stringify(value);
    throw new Error(
      `"${textOf(expression)}" is not a count of decimals from 0 to ${MOST_DIGITS}: ${found}`,
    );
  }
  return value;
}

/** The rows of a list. A row that is no object stands under `value`. */
export function asRows(value: unknown, name: string): Entries[] {
  if (!Array.isArray(value)) {
    throw new Error(`"${name}" is not a list`);
  }
  return value.map((row) => (isObject(row) ? row : { value: row }));
}

const rowsOf = (list: Expression, scope: Scope): Entries[] =>
  asRows(evaluate(list, scope), textOf(list));

function sumOf(list: Expression, addend: Expression, scope: Scope): number {
  // A row without a value adds nothing, as an empty cell does in a table's total.
  const amountOf = (values: Entries): number => {
    const value = evaluate(addend, { values, parent: scope });
    return value === undefined ? 0 : numberOf(value, addend);
  };
  return rowsOf(list, scope).reduce((total, values) => total + amountOf(values), 0);
}

const roundedOf = (value: Expression, digits: Expression, scope: Scope): number =>
  rounded(numberOf(evaluate(value, scope), value), digitsOf(evaluate(digits, scope), digits));

function evaluateCall(call: Call, scope: Scope): unknown {
  const [first, second, ...others] = call.inputs;
  if (first !== undefined && second !== undefined && others.length === 0) {
    if (call.name === "round") {
      return roundedOf(first, second, scope);
    }
    if (call.name === "sum") {
      return sumOf(first, second, scope);
    }
  }
  if (call.name === "count" && first !== undefined && second === undefined) {
    return rowsOf(first, scope).length;
  }
  throw new Error(
    `unknown: ${call.name}() with ${call.inputs.length} argument(s), ` +
      "allowed: sum(list, expression), count(list), round(value, digits)",
  );
}

/** Two texts are ordered as texts; anything else must be two numbers. */
function compare(binary: Binary, left: unknown, right: unknown): boolean {
  const isBefore = ORDERING_BY_OPERATOR[binary.operator];
  if (isBefore === undefined) {
    throw new Error(`${binary.operator} orders nothing`);
  }
  if (typeof left === "string" && typeof right === "string") {
    return isBefore(left, right);
  }
  return isBefore(numberOf(left, binary.left), numberOf(right, binary.right));
}

function compute(binary: Binary, left: unknown, right: unknown): number {
  const computed = ARITHMETIC_BY_OPERATOR[binary.operator];
  if (computed === undefined) {
    throw new Error(`${binary.operator} computes nothing`);
  }
  const dividend = numberOf(left, binary.left);
  const divisor = numberOf(right, binary.right);
  if (binary.operator === "/" && divisor === 0) {
    throw new Error(`"${textOf(binary)}" divides by 0`);
  }
  return computed(dividend, divisor);
}

function evaluateBinary(binary: Binary, scope: Scope): unknown {
  const left = evaluate(binary.left, scope);
  const right = evaluate(binary.right, scope);
  if (binary.operator === "==") {
    return left === right;
  }
  if (binary.operator === "!=") {
    return left !== right;
  }
  return isComparison(binary.operator)
    ? compare(binary, left, right)
    : compute(binary, left, right);
}

export function evaluate(expression: Expression, scope: Scope): unknown {
  switch (expression.kind) {
    case ExpressionKind.literal:
      return expression.value;
    case ExpressionKind.path:
      return lookup(expression.path, scope);
    case ExpressionKind.call:
      return evaluateCall(expression, scope);
    default:
      return evaluateBinary(expression, scope);
  }
}

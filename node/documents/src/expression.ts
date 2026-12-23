// The expressions of a definition as a tree: paths, numbers, 'texts', + - * /, comparisons and
// calls.

export const ExpressionKind = {
  literal: "literal",
  path: "path",
  binary: "binary",
  call: "call",
} as const;
export type ExpressionKind = (typeof ExpressionKind)[keyof typeof ExpressionKind];

export type Literal = { kind: typeof ExpressionKind.literal; value: string | number };
export type PathRead = { kind: typeof ExpressionKind.path; path: string };
export type Binary = {
  kind: typeof ExpressionKind.binary;
  operator: string;
  left: Expression;
  right: Expression;
};
export type Call = { kind: typeof ExpressionKind.call; name: string; inputs: Expression[] };
export type Expression = Literal | PathRead | Binary | Call;

/**
 * Where a path is read. `shown` holds, by path, what a table's row already shows: a later column
 * computes from it, as the sheet's formula does.
 */
export type Scope = {
  values: Record<string, unknown>;
  parent?: Scope;
  shown?: ReadonlyMap<string, unknown>;
};

/** How tightly an operator binds. A sign that is no operator has the level `NO_OPERATOR`. */
export const NO_OPERATOR = 0;
export const COMPARISON = 1;
const SUM = 2;
const PRODUCT = 3;
const LEVEL_BY_OPERATOR: Record<string, number> = {
  "==": COMPARISON,
  "!=": COMPARISON,
  "<": COMPARISON,
  ">": COMPARISON,
  "<=": COMPARISON,
  ">=": COMPARISON,
  "+": SUM,
  "-": SUM,
  "*": PRODUCT,
  "/": PRODUCT,
};

/** A name such as toString is no operator, so the level is asked of the table's own keys alone. */
export const levelOf = (operator: string): number =>
  Object.hasOwn(LEVEL_BY_OPERATOR, operator)
    ? (LEVEL_BY_OPERATOR[operator] ?? NO_OPERATOR)
    : NO_OPERATOR;

export const isComparison = (operator: string): boolean => levelOf(operator) === COMPARISON;

/** A negative number is written as 0 - n by the parser; it computes nothing. */
export const isNegativeLiteral = (expression: Expression): boolean =>
  expression.kind === ExpressionKind.binary &&
  expression.operator === "-" &&
  expression.left.kind === ExpressionKind.literal &&
  expression.left.value === 0 &&
  expression.right.kind === ExpressionKind.literal;

/**
 * Whether the expression computes a value, by arithmetic or a call, instead of reading and
 * comparing.
 */
export function computes(expression: Expression): boolean {
  if (expression.kind === ExpressionKind.call) {
    return true;
  }
  if (expression.kind !== ExpressionKind.binary || isNegativeLiteral(expression)) {
    return false;
  }
  return (
    !isComparison(expression.operator) || computes(expression.left) || computes(expression.right)
  );
}

/** The paths that the expression reads, in the order in which it names them. */
export function pathsOf(expression: Expression): string[] {
  switch (expression.kind) {
    case ExpressionKind.path:
      return [expression.path];
    case ExpressionKind.binary:
      return [...pathsOf(expression.left), ...pathsOf(expression.right)];
    case ExpressionKind.call:
      return expression.inputs.flatMap(pathsOf);
    default:
      return [];
  }
}

/** The expression as a message names it. */
export function textOf(expression: Expression): string {
  switch (expression.kind) {
    case ExpressionKind.literal:
      return String(expression.value);
    case ExpressionKind.path:
      return expression.path;
    case ExpressionKind.call:
      return `${expression.name}(…)`;
    default:
      return `${textOf(expression.left)} ${expression.operator} ${textOf(expression.right)}`;
  }
}

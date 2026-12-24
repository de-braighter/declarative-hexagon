/** A JsonLogic document as json-logic-java 1.1.0 parses it: literals, arrays, variables and operations. */
export const NodeKind = {
  literal: "literal",
  array: "array",
  variable: "variable",
  operation: "operation",
} as const;
export type NodeKind = (typeof NodeKind)[keyof typeof NodeKind];

export type Literal = number | string | boolean | null;

export type LogicNode =
  | { readonly kind: typeof NodeKind.literal; readonly value: Literal }
  | { readonly kind: typeof NodeKind.array; readonly items: readonly LogicNode[] }
  | { readonly kind: typeof NodeKind.variable; readonly key: LogicNode; readonly fallback: LogicNode }
  | {
      readonly kind: typeof NodeKind.operation;
      readonly operator: Operator;
      readonly arguments: readonly LogicNode[];
    };

/** The 34 pure operators of the library that a document may name; `log` writes to the console and is left out. */
export const Operator = {
  variable: "var",
  add: "+",
  subtract: "-",
  multiply: "*",
  divide: "/",
  remainder: "%",
  minimum: "min",
  maximum: "max",
  greater: ">",
  greaterOrEqual: ">=",
  less: "<",
  lessOrEqual: "<=",
  condition: "if",
  ternary: "?:",
  equal: "==",
  unequal: "!=",
  strictlyEqual: "===",
  strictlyUnequal: "!==",
  not: "!",
  truth: "!!",
  and: "and",
  or: "or",
  map: "map",
  filter: "filter",
  reduce: "reduce",
  all: "all",
  some: "some",
  none: "none",
  merge: "merge",
  in: "in",
  concatenate: "cat",
  substring: "substr",
  missing: "missing",
  missingSome: "missing_some",
} as const;
export type Operator = (typeof Operator)[keyof typeof Operator];

const OPERATORS: ReadonlySet<string> = new Set(Object.values(Operator));
export const isOperator = (name: string): name is Operator => OPERATORS.has(name);

export const NULL_NODE: LogicNode = { kind: NodeKind.literal, value: null };

const EXACTLY_TWO: ReadonlySet<Operator> = new Set([
  Operator.equal,
  Operator.unequal,
  Operator.strictlyEqual,
  Operator.strictlyUnequal,
  Operator.map,
  Operator.filter,
  Operator.all,
  Operator.some,
  Operator.none,
]);
const AT_LEAST_ONE: ReadonlySet<Operator> = new Set([Operator.and, Operator.or]);
const TWO = 2;
const THREE = 3;

/** Whether an operator takes a count of arguments, as Java's provider checks it at load. */
export function takesCount(operator: Operator, count: number): boolean {
  if (EXACTLY_TWO.has(operator)) {
    return count === TWO;
  }
  if (AT_LEAST_ONE.has(operator)) {
    return count >= 1;
  }
  switch (operator) {
    case Operator.substring:
      return count === TWO || count === THREE;
    case Operator.reduce:
      return count === THREE;
    case Operator.missingSome:
      return count >= TWO;
    case Operator.variable:
      return count <= TWO;
    default:
      return true;
  }
}

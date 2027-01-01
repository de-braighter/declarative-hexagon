import type { Type } from "./type.ts";

/** The operations of an expression tree, as Java's Kernel.Expr names them. */
export const Operation = {
  number: "number",
  string: "string",
  boolean: "boolean",
  empty: "empty",
  reference: "ref",
  field: "field",
  has: "has",
  isNull: "isNull",
  conditional: "if",
  and: "and",
  or: "or",
  not: "not",
  record: "record",
  fold: "fold",
  add: "+",
  subtract: "-",
  multiply: "*",
  divide: "/",
  power: "**",
  negate: "neg",
  less: "<",
  lessOrEqual: "<=",
  greater: ">",
  greaterOrEqual: ">=",
  equal: "==",
  notEqual: "!=",
  round: "round",
  utf16Length: "utf16Length",
  append: "append",
  daysBetween: "daysBetween",
  plusDays: "plusDays",
  template: "template",
} as const;
export type Operation = (typeof Operation)[keyof typeof Operation];

/**
 * An expression after parsing and type checking. A token is data: a literal, a name or a field.
 * A template call holds its argument and its body, whose `x` reads the argument once (BOUNDS.md, W3).
 */
export interface Expression {
  readonly operation: Operation;
  readonly type: Type;
  readonly token: string | null;
  readonly arguments: readonly Expression[];
  readonly fields: ReadonlyMap<string, Expression>;
}

const NO_FIELDS: ReadonlyMap<string, Expression> = new Map();

export const expressionOf = (
  operation: Operation,
  type: Type,
  token: string | null,
  ...operands: Expression[]
): Expression => ({ operation, type, token, arguments: operands, fields: NO_FIELDS });

export const referenceOf = (name: string, type: Type): Expression =>
  expressionOf(Operation.reference, type, name);

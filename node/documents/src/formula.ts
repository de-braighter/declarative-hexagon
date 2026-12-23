// The formula of a cell that computes, for a sheet that computes it again.
import { evaluate } from "./evaluate.ts";
import {
  ExpressionKind,
  isComparison,
  isNegativeLiteral,
  textOf,
  type Expression,
  type Scope,
} from "./expression.ts";
import type { Formula } from "./model.ts";

type Part = Formula[number];

function constantOf(expression: Expression, scope: Scope): string {
  const value = evaluate(expression, scope);
  if (typeof value !== "number") {
    throw new Error(`"${textOf(expression)}" is not a number: ${JSON.stringify(value)}`);
  }
  return String(value);
}

/**
 * A live formula over the row's own columns. A value that no column shows becomes a constant.
 *
 * @param columnsByPath the place of each column that shows a path
 * @returns undefined where the expression computes nothing
 */
export function toFormula(
  expression: Expression,
  scope: Scope,
  columnsByPath: ReadonlyMap<string, number>,
): Formula | undefined {
  if (
    expression.kind !== ExpressionKind.binary ||
    isComparison(expression.operator) ||
    isNegativeLiteral(expression)
  ) {
    return undefined;
  }
  const partsOf = (part: Expression): Part[] => {
    if (part.kind === ExpressionKind.binary) {
      return ["(", ...partsOf(part.left), part.operator, ...partsOf(part.right), ")"];
    }
    const col = part.kind === ExpressionKind.path ? columnsByPath.get(part.path) : undefined;
    return [col === undefined ? constantOf(part, scope) : { col }];
  };
  // The outermost brackets say nothing.
  return partsOf(expression).slice(1, -1);
}

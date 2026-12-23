// The rows of a table: a cell per column, and the formula of a cell that computes.
import { cellOfSource, hasPlaceholder, type Labelled } from "./cells.ts";
import { readExpression, type Context } from "./context.ts";
import { ExpressionKind, type Scope } from "./expression.ts";
import { isNumeric, MONEY_DIGITS } from "./format.ts";
import { toFormula } from "./formula.ts";
import { Format, type Cell, type Formula } from "./model.ts";
import type { Parsed } from "./parse.ts";
import type { Entries } from "./record.ts";

/** A column as the definition names it. A text with placeholders has no expression to parse. */
export type ColumnPlan = Labelled & { parsed?: Parsed };

export function planOf(labelled: Labelled, context: Context): ColumnPlan {
  if (hasPlaceholder(labelled.source)) {
    return labelled;
  }
  return { ...labelled, parsed: readExpression(labelled.source, context.expressions) };
}

/** The path that a column shows as it is, or undefined where it computes or writes a text. */
function pathOf(plan: ColumnPlan): string | undefined {
  const expression = plan.parsed?.expression;
  return expression?.kind === ExpressionKind.path ? expression.path : undefined;
}

function columnsByPathOf(plans: readonly ColumnPlan[]): Map<string, number> {
  const columnsByPath = new Map<string, number>();
  for (const [index, plan] of plans.entries()) {
    const path = pathOf(plan);
    if (path !== undefined) {
      columnsByPath.set(path, index);
    }
  }
  return columnsByPath;
}

/**
 * The sheet computes what the cell holds: an amount of money rounded, so its SUM equals the total
 * of Word and PDF.
 */
const formulaOfMoney = (formula: Formula): Formula => ["ROUND(", ...formula, `,${MONEY_DIGITS})`];

function withFormula(
  cell: Cell,
  plan: ColumnPlan,
  row: Scope,
  columnsByPath: ReadonlyMap<string, number>,
): Cell {
  const formula =
    plan.parsed && isNumeric(cell)
      ? toFormula(plan.parsed.expression, row, columnsByPath)
      : undefined;
  if (!formula) {
    return cell;
  }
  return { ...cell, formula: cell.format === Format.money ? formulaOfMoney(formula) : formula };
}

/**
 * The cells of one row. The columns that show a path are read first: a column that computes then
 * reads the amounts as the row shows them, rounded, so Word, PDF and the sheet's formula agree.
 */
function cellsOfRow(
  values: Entries,
  plans: readonly ColumnPlan[],
  columnsByPath: ReadonlyMap<string, number>,
  scope: Scope,
  context: Context,
): Cell[] {
  const shown = new Map<string, unknown>();
  const cellOfPath = (plan: ColumnPlan): Cell | undefined => {
    const path = pathOf(plan);
    if (path === undefined) {
      return undefined;
    }
    const cell = cellOfSource(plan.source, { values, parent: scope }, context);
    if (cell.format === Format.money) {
      shown.set(path, cell.value);
    }
    return cell;
  };
  const cellsOfPaths = plans.map(cellOfPath);
  const row: Scope = { values, parent: scope, shown };
  const cellOfColumn = (plan: ColumnPlan, index: number): Cell =>
    withFormula(
      cellsOfPaths[index] ?? cellOfSource(plan.source, row, context),
      plan,
      row,
      columnsByPath,
    );
  return plans.map(cellOfColumn);
}

/** The cells of one column, from the top. */
export const columnAt = (rows: readonly Cell[][], index: number): Cell[] =>
  rows.flatMap((row) => row.slice(index, index + 1));

/** One column has one number format: a single decimal makes the whole column decimal. */
function unifyNumbers(column: readonly Cell[]): void {
  if (!column.some((cell) => cell.format === Format.number)) {
    return;
  }
  for (const cell of column) {
    cell.format = cell.format === Format.int ? Format.number : cell.format;
  }
}

export function rowsOf(
  data: readonly Entries[],
  plans: readonly ColumnPlan[],
  scope: Scope,
  context: Context,
): Cell[][] {
  const columnsByPath = columnsByPathOf(plans);
  const rows = data.map((values) => cellsOfRow(values, plans, columnsByPath, scope, context));
  for (const index of plans.keys()) {
    unifyNumbers(columnAt(rows, index));
  }
  return rows;
}

// A table: its columns, its rows and its totals.
import { labelledOf } from "./cells.ts";
import { type Context, readExpression } from "./context.ts";
import { asRows, evaluate } from "./evaluate.ts";
import type { Scope } from "./expression.ts";
import { isNumeric, shownTextOf } from "./format.ts";
import { BlockKind, type Cell, type Column, type Table } from "./model.ts";
import { type Entries, isWholeNumber } from "./record.ts";
import { type ColumnPlan, columnAt, planOf, rowsOf } from "./table-rows.ts";
import { totalsOf } from "./table-totals.ts";

/** The bounds of a column's weight, in signs, and the room around its longest text. */
const LEAST_WEIGHT = 8;
const MOST_WEIGHT = 40;
const PADDING = 2;

function dataOf(item: Entries, scope: Scope, context: Context): Entries[] {
  const source = String(item.table);
  const { expression } = readExpression(source, context.expressions);
  return asRows(evaluate(expression, scope), source);
}

/** Without columns, a table shows every key of its first row. */
function plansOf(item: Entries, data: readonly Entries[], context: Context): ColumnPlan[] {
  const keys = Object.keys(data[0] ?? {});
  if (item.columns === undefined && keys.some(isWholeNumber)) {
    throw new Error(
      "table: a key of the rows is a whole number, which does not keep its place; name the columns",
    );
  }
  return labelledOf(item.columns ?? keys).map((labelled) => planOf(labelled, context));
}

/**
 * A column is as wide as its longest text, within bounds, and numeric where every value is a
 * number.
 */
function columnOf(label: string, cells: readonly Cell[], context: Context): Column {
  const filled = cells.filter((cell) => cell.value !== undefined);
  const widths = cells.map((cell) => shownTextOf(cell, context.theme).length + PADDING);
  const widest = Math.max(LEAST_WEIGHT, label.length + PADDING, ...widths);
  return {
    label,
    numeric: filled.length > 0 && filled.every(isNumeric),
    weight: Math.min(MOST_WEIGHT, widest),
  };
}

export function tableOf(item: Entries, scope: Scope, context: Context): Table {
  const data = dataOf(item, scope, context);
  const plans = plansOf(item, data, context);
  const rows = rowsOf(data, plans, scope, context);
  const totals = totalsOf(item, plans, rows, scope, context);
  const cellsOfColumn = (index: number): Cell[] => {
    const total = totals?.[index];
    return total ? [...columnAt(rows, index), total] : columnAt(rows, index);
  };
  const columns = plans.map((plan, index) => columnOf(plan.label, cellsOfColumn(index), context));
  const total = totals && { totals };
  return { kind: BlockKind.table, columns, rows, ...total, totalLabel: context.theme.total };
}

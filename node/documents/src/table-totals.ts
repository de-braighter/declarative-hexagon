// The totals of a table: a sum of a column, or a value that the data holds.
import { cellOfSource } from "./cells.ts";
import { CORE_SUM, type Context, Expressions } from "./context.ts";
import type { Scope } from "./expression.ts";
import { isNumeric, MONEY_DIGITS } from "./format.ts";
import { type Cell, Format } from "./model.ts";
import { type Entries, isRecord } from "./record.ts";
import { rounded } from "./rounding.ts";
import { type ColumnPlan, columnAt } from "./table-rows.ts";

/**
 * What a table says of its totals: the columns to sum, and the expression of each total that the
 * data holds.
 */
type TotalPlan = { summed: readonly string[]; sourcesByLabel: ReadonlyMap<string, string> };

const hasColumn = (plans: readonly ColumnPlan[], label: string): boolean =>
  plans.some((plan) => plan.label === label);

function summedOf(item: Entries, plans: readonly ColumnPlan[], context: Context): string[] {
  const summed = item.sum === undefined ? [] : [item.sum].flat().map(String);
  if (summed.length > 0 && context.expressions === Expressions.core) {
    throw new Error(CORE_SUM);
  }
  for (const label of summed) {
    if (!hasColumn(plans, label)) {
      throw new Error(`sum: there is no column "${label}"`);
    }
  }
  return summed;
}

/** A total that the data holds: {Column: expression}, read beside the table, not in a row. */
function sourcesByLabelOf(
  item: Entries,
  plans: readonly ColumnPlan[],
  summed: readonly string[],
): Map<string, string> {
  if (item.totals !== undefined && !isRecord(item.totals)) {
    throw new Error("totals: expected {Column: expression}");
  }
  const sourcesByLabel = new Map<string, string>();
  for (const [label, source] of Object.entries(item.totals ?? {})) {
    if (!hasColumn(plans, label)) {
      throw new Error(`totals: there is no column "${label}"`);
    }
    if (summed.includes(label)) {
      throw new Error(`totals: column "${label}" is summed already`);
    }
    sourcesByLabel.set(label, String(source));
  }
  return sourcesByLabel;
}

/** The sum of a column. A cell without a value adds nothing. */
function sumOf(column: readonly Cell[], plan: ColumnPlan): Cell {
  if (column.some((cell) => cell.value !== undefined && !isNumeric(cell))) {
    throw new Error(`sum: column "${plan.label}" is not numeric`);
  }
  const filled = column.find((cell) => cell.value !== undefined);
  const format = filled?.format ?? plan.parsed?.format ?? Format.int;
  const amountOf = (cell: Cell): number => (typeof cell.value === "number" ? cell.value : 0);
  const total = column.reduce((sum, cell) => sum + amountOf(cell), 0);
  // Rounded lines can add up to 100.35000000000001.
  return {
    value: format === Format.money ? rounded(total, MONEY_DIGITS) : total,
    format,
    sum: true,
  };
}

/**
 * The total of each column, or undefined for a column that has none.
 *
 * @returns undefined where the table names no total at all
 */
export function totalsOf(
  item: Entries,
  plans: readonly ColumnPlan[],
  rows: readonly Cell[][],
  scope: Scope,
  context: Context,
): (Cell | undefined)[] | undefined {
  const summed = summedOf(item, plans, context);
  const plan: TotalPlan = { summed, sourcesByLabel: sourcesByLabelOf(item, plans, summed) };
  if (plan.summed.length === 0 && plan.sourcesByLabel.size === 0) {
    return undefined;
  }
  const totalOf = (column: ColumnPlan, index: number): Cell | undefined => {
    const source = plan.sourcesByLabel.get(column.label);
    if (source !== undefined) {
      return cellOfSource(source, scope, context);
    }
    return plan.summed.includes(column.label) ? sumOf(columnAt(rows, index), column) : undefined;
  };
  return plans.map(totalOf);
}

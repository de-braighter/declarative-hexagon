// A table: its columns, its rows and its totals.
import { cell, named } from "./cells.ts";
import { CORE_SUM, Expressions, isMap, read, type Ctx, type Map_ } from "./context.ts";
import { asRows, evaluate, toFormula, type Scope } from "./expr.ts";
import { isNumeric, MONEY_DIGITS, rounded, show } from "./format.ts";
import type { Block, Cell } from "./model.ts";

export function table(item: Map_, scope: Scope, ctx: Ctx): Block {
  const data = asRows(evaluate(read(String(item.table), ctx).expr, scope), String(item.table));
  const keys = Object.keys(data[0] ?? {});
  if (item.columns === undefined && keys.some((k) => /^(0|[1-9]\d*)$/.test(k))) throw new Error("table: a key of the rows is a whole number, which does not keep its place; name the columns");
  const defs = named(item.columns ?? keys);
  const parsed = defs.map(([, source]) => (source.includes("{") ? undefined : read(source, ctx)));
  const byPath = new Map(parsed.flatMap((p, i) => (p?.expr.t === "path" ? [[p.expr.p, i] as const] : [])));
  const rows = data.map((vars) => {
    // A column that computes reads the amounts as the row shows them, rounded, so Word, PDF and the sheet's formula agree.
    const shown = new Map<string, unknown>();
    const row: Scope = { vars, parent: scope, shown };
    const paths = defs.map(([, source], i) => (parsed[i]?.expr.t === "path" ? cell(source, { vars, parent: scope }, ctx) : undefined));
    paths.forEach((c, i) => { const p = parsed[i]?.expr; if (c && p?.t === "path" && c.format === "money") shown.set(p.p, c.value); });
    return defs.map(([, source], i): Cell => {
      const p = parsed[i];
      const c = paths[i] ?? cell(source, row, ctx);
      const formula = p && isNumeric(c) ? toFormula(p.expr, row, byPath) : undefined;
      if (!formula) return c;
      // The sheet computes what the cell holds: an amount of money rounded, so its SUM equals the total of Word and PDF.
      return { ...c, formula: c.format === "money" ? [`ROUND(`, ...formula, `,${MONEY_DIGITS})`] : formula };
    });
  });
  // One column has one number format: a single decimal makes the whole column decimal.
  defs.forEach((_, i) => {
    const column = rows.map((r) => r[i]!); // every row has every column
    if (column.some((c) => c.format === "number")) for (const c of column) if (c.format === "int") c.format = "number";
  });
  const sum = item.sum === undefined ? [] : [item.sum].flat().map(String);
  if (sum.length > 0 && ctx.expressions === Expressions.core) throw new Error(CORE_SUM);
  for (const s of sum) if (!defs.some(([label]) => label === s)) throw new Error(`sum: there is no column "${s}"`);
  // A total that the data holds: {Column: expression}, read beside the table, not in a row.
  if (item.totals !== undefined && !isMap(item.totals)) throw new Error("totals: expected {Column: expression}");
  const given = new Map(Object.entries(item.totals ?? {}).map(([label, e]) => [label, String(e)]));
  for (const label of given.keys()) {
    if (!defs.some(([l]) => l === label)) throw new Error(`totals: there is no column "${label}"`);
    if (sum.includes(label)) throw new Error(`totals: column "${label}" is summed already`);
  }
  const totals = sum.length === 0 && given.size === 0 ? undefined : defs.map(([label], i): Cell | undefined => {
    const own = given.get(label);
    if (own !== undefined) return cell(own, scope, ctx);
    if (!sum.includes(label)) return undefined;
    const column = rows.map((r) => r[i]!);
    if (column.some((c) => c.value !== undefined && !isNumeric(c))) throw new Error(`sum: column "${label}" is not numeric`);
    const format = column.find((c) => c.value !== undefined)?.format ?? parsed[i]?.format ?? "int";
    const total = column.reduce((n, c) => n + ((c.value as number | undefined) ?? 0), 0);
    return { value: format === "money" ? rounded(total, MONEY_DIGITS) : total, format, sum: true }; // rounded lines can add up to 100.35000000000001
  });
  const columns = defs.map(([label], i) => {
    const cells = [...rows.map((r) => r[i]!), ...(totals?.[i] ? [totals[i]!] : [])];
    const filled = cells.filter((c) => c.value !== undefined);
    return { label, numeric: filled.length > 0 && filled.every(isNumeric), weight: Math.min(40, Math.max(8, label.length + 2, ...cells.map((c) => show(c, ctx.theme).length + 2))) };
  });
  return { kind: "table", columns, rows, totals, totalLabel: ctx.theme.total };
}

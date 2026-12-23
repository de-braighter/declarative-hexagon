// The blocks of a body: which kind an entry is, and what `if`, `each` and `align` do to it.
import { cell, named } from "./cells.ts";
import { at, isMap, only, read, type Ctx, type Map_ } from "./context.ts";
import { asRows, evaluate, type Scope } from "./expr.ts";
import type { Align, Block } from "./model.ts";
import { table } from "./table.ts";
import { text } from "./text.ts";

export function unbroken(bs: Block[], where: string): Block[] {
  if (bs.some((b) => b.kind === "pagebreak")) throw new Error(`the page break --- is not allowed in: ${where}`);
  return bs;
}
export const aligned = (bs: Block[], align: Align): Block[] => bs.map((b) => {
  if (b.kind === "row") return { ...b, cells: b.cells.map((c) => ({ ...c, blocks: aligned(c.blocks, align) })) };
  if (b.kind === "heading" || b.kind === "paragraph" || b.kind === "image") return { ...b, align: b.align ?? align };
  if (b.kind === "pagebreak") return b;
  throw new Error("align applies to text and images only");
});

export const KINDS = ["text", "fields", "table", "row", "body"] as const;
export function blocks(body: unknown, scope: Scope, ctx: Ctx, where: string): Block[] {
  return (Array.isArray(body) ? body : [body]).flatMap((item, i) => at(`${where}[${i + 1}]`, () => block(item, scope, ctx, `${where}[${i + 1}]`)));
}
export function block(item: unknown, scope: Scope, ctx: Ctx, where: string): Block[] {
  if (typeof item === "string") return text(item, scope, ctx);
  if (!isMap(item)) throw new Error("expected text or a block");
  const kind = KINDS.filter((k) => k in item);
  if (kind.length !== 1) throw new Error(`exactly one of ${KINDS.join(", ")} is needed, found: ${Object.keys(item).join(", ")}`);
  only(item, ["if", "each", "align", kind[0]!, ...(kind[0] === "table" ? ["columns", "sum", "totals"] : kind[0] === "row" ? ["widths"] : [])], "block"); // length checked above
  if (item.each !== undefined) {
    const { each, ...rest } = item;
    return asRows(evaluate(read(String(each), ctx).expr, scope), String(each)).flatMap((vars) => block(rest, { vars, parent: scope }, ctx, where));
  }
  if (item.if !== undefined) {
    const test = evaluate(read(String(item.if), ctx).expr, scope);
    if (!test || (Array.isArray(test) && test.length === 0)) return [];
  }
  if (item.align !== undefined) {
    const { align, if: _done, ...rest } = item;
    if (align !== "left" && align !== "center" && align !== "right") throw new Error("align: left, center or right");
    return aligned(block(rest, scope, ctx, where), align);
  }
  if (kind[0] === "row") return [row(item, scope, ctx, where)];
  if (kind[0] === "text") return text(String(item.text), scope, ctx);
  if (kind[0] === "body") return blocks(item.body, scope, ctx, `${where}.body`);
  if (kind[0] === "fields") return [{ kind: "fields", rows: named(item.fields).map(([label, e]) => ({ label, cell: cell(e, scope, ctx) })) }];
  const built = table(item, scope, ctx);
  // An empty list without columns names no column, and a table of none is no table.
  return built.kind === "table" && built.columns.length === 0 ? [] : [built];
}

/** Each entry is one cell: a block, or a list of blocks that stand below each other. */
export function row(item: Map_, scope: Scope, ctx: Ctx, where: string): Block {
  if (!Array.isArray(item.row) || item.row.length === 0) throw new Error("row: expected a list");
  const cells: unknown[] = item.row;
  const widths = (item.widths ?? cells.map(() => 1)) as number[];
  if (!Array.isArray(widths) || widths.length !== cells.length || widths.some((w) => typeof w !== "number" || w <= 0)) throw new Error(`widths: ${cells.length} numbers above 0 are needed`);
  const all = widths.reduce((a, b) => a + b, 0);
  return { kind: "row", cells: cells.map((c, i) => ({ share: widths[i]! / all, blocks: unbroken(blocks(c, scope, ctx, `${where}.row[${i + 1}]`), "row") })) }; // same length, checked above
}

// The blocks of a body: which kind an entry is, and what `if`, `each` and `align` do to it.
import { cellOfSource, labelledOf, type Labelled } from "./cells.ts";
import { allowOnly, inPlace, readExpression, type Context } from "./context.ts";
import { asRows, evaluate } from "./evaluate.ts";
import type { Scope } from "./expression.ts";
import { alignedBlocks, refusePageBreaks } from "./layout.ts";
import { Align, BlockKind, type Block, type Field, type Row } from "./model.ts";
import { isRecord, type Entries } from "./record.ts";
import { tableOf } from "./table.ts";
import { blocksOfText } from "./text.ts";

/** The kinds of a block as a definition writes them; an entry names exactly one. */
const EntryKind = {
  text: "text",
  fields: "fields",
  table: "table",
  row: "row",
  body: "body",
} as const;
type EntryKind = (typeof EntryKind)[keyof typeof EntryKind];

const ENTRY_KINDS = Object.values(EntryKind);
const KEYS_OF_EVERY_KIND = ["if", "each", "align"];
const KEYS_BY_KIND: Record<EntryKind, readonly string[]> = {
  [EntryKind.text]: [],
  [EntryKind.fields]: [],
  [EntryKind.table]: ["columns", "sum", "totals"],
  [EntryKind.row]: ["widths"],
  [EntryKind.body]: [],
};
const ALIGNS: readonly unknown[] = Object.values(Align);
const isAlign = (value: unknown): value is Align => ALIGNS.includes(value);
const isAWidth = (value: unknown): value is number => typeof value === "number" && value > 0;

function kindOf(item: Entries): EntryKind {
  const [kind, ...others] = ENTRY_KINDS.filter((candidate) => candidate in item);
  if (kind === undefined || others.length > 0) {
    const found = Object.keys(item).join(", ");
    throw new Error(`exactly one of ${ENTRY_KINDS.join(", ")} is needed, found: ${found}`);
  }
  allowOnly(item, [...KEYS_OF_EVERY_KIND, kind, ...KEYS_BY_KIND[kind]], "block");
  return kind;
}

/** The share of each cell in the width of its row. Without widths, the cells share it alike. */
function sharesOf(item: Entries, count: number): number[] {
  const widths = item.widths ?? Array.from({ length: count }, () => 1);
  if (!Array.isArray(widths) || widths.length !== count || !widths.every(isAWidth)) {
    throw new Error(`widths: ${count} numbers above 0 are needed`);
  }
  const whole = widths.reduce((sum, width) => sum + width, 0);
  return widths.map((width) => width / whole);
}

/** Each entry is one cell: a block, or a list of blocks that stand below each other. */
function rowOf(item: Entries, scope: Scope, context: Context, where: string): Row {
  if (!Array.isArray(item.row) || item.row.length === 0) {
    throw new Error("row: expected a list");
  }
  const entries: unknown[] = item.row;
  const blocksAt = (index: number): Block[] =>
    refusePageBreaks(blocksOf(entries[index], scope, context, `${where}.row[${index + 1}]`), "row");
  const cells = sharesOf(item, entries.length).map((share, index) => ({
    share,
    blocks: blocksAt(index),
  }));
  return { kind: BlockKind.row, cells };
}

/**
 * Whether an `if` shows its block: a value that is none, false, 0, an empty text or an empty list
 * does not.
 */
function holds(condition: unknown, scope: Scope, context: Context): boolean {
  const { expression } = readExpression(String(condition), context.expressions);
  const answer = evaluate(expression, scope);
  return Boolean(answer) && !(Array.isArray(answer) && answer.length === 0);
}

/** What stands beside `each` is built once per row of the list, in the scope of that row. */
function repeated(item: Entries, scope: Scope, context: Context, where: string): Block[] {
  const { each, ...once } = item;
  const source = String(each);
  const { expression } = readExpression(source, context.expressions);
  return asRows(evaluate(expression, scope), source).flatMap((values) =>
    blocksOfEntry(once, { values, parent: scope }, context, where),
  );
}

function alignedEntry(item: Entries, scope: Scope, context: Context, where: string): Block[] {
  // The `if` has held already, so it is not asked a second time.
  const { align, if: _held, ...plain } = item;
  if (!isAlign(align)) {
    throw new Error("align: left, center or right");
  }
  return alignedBlocks(blocksOfEntry(plain, scope, context, where), align);
}

function fieldsOf(item: Entries, scope: Scope, context: Context): Field[] {
  const fieldOf = ({ label, source }: Labelled): Field => ({
    label,
    cell: cellOfSource(source, scope, context),
  });
  return labelledOf(item.fields).map(fieldOf);
}

function blocksOfKind(
  kind: EntryKind,
  item: Entries,
  scope: Scope,
  context: Context,
  where: string,
): Block[] {
  switch (kind) {
    case EntryKind.row:
      return [rowOf(item, scope, context, where)];
    case EntryKind.text:
      return blocksOfText(String(item.text), scope, context);
    case EntryKind.body:
      return blocksOf(item.body, scope, context, `${where}.body`);
    case EntryKind.fields:
      return [{ kind: BlockKind.fields, rows: fieldsOf(item, scope, context) }];
    default: {
      const table = tableOf(item, scope, context);
      // An empty list without columns names no column, and a table of none is no table.
      return table.columns.length === 0 ? [] : [table];
    }
  }
}

function blocksOfEntry(item: unknown, scope: Scope, context: Context, where: string): Block[] {
  if (typeof item === "string") {
    return blocksOfText(item, scope, context);
  }
  if (!isRecord(item)) {
    throw new Error("expected text or a block");
  }
  const kind = kindOf(item);
  if (item.each !== undefined) {
    return repeated(item, scope, context, where);
  }
  if (item.if !== undefined && !holds(item.if, scope, context)) {
    return [];
  }
  if (item.align !== undefined) {
    return alignedEntry(item, scope, context, where);
  }
  return blocksOfKind(kind, item, scope, context, where);
}

/**
 * The blocks of a body, which is one entry or a list of entries. Each refusal names its entry,
 * counted from 1.
 */
export function blocksOf(body: unknown, scope: Scope, context: Context, where: string): Block[] {
  const entries: unknown[] = Array.isArray(body) ? body : [body];
  const blocksAt = (entry: unknown, index: number): Block[] => {
    const place = `${where}[${index + 1}]`;
    return inPlace(place, () => blocksOfEntry(entry, scope, context, place));
  };
  return entries.flatMap(blocksAt);
}

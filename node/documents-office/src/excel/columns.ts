// The columns of a sheet: how many a block needs, which of them the blocks of a row get, and how
// wide each is.
import { type Block, BlockKind, type Row, shownTextOf, type Theme } from "@de-braighter/hexagon-documents";
import { sumOf } from "../measures.ts";

/** The columns from..to of a sheet, counted from 1, both included. */
export type Span = { from: number; to: number };

/** Widths are characters of the default font, as Excel counts them. */
const DEFAULT_WIDTH = 14;
const WIDEST_FIELD = 40;
const NARROWEST_VALUE = 14;
/** The room that a cell leaves around its text. */
const PADDING = 2;
/** The empty column between two blocks side by side. */
const GAP_WIDTH = 3;
const FIELD_COLUMNS = 2;
/** The width of a sheet without a table, about that of an upright page. */
const PAGE_WIDTH = 90;

const columnsOfCell = (cell: Row["cells"][number]): number =>
  Math.max(1, ...cell.blocks.map(neededColumnsOf));

/** The columns a block needs at least. The blocks of a row stand one empty column apart. */
export function neededColumnsOf(block: Block): number {
  switch (block.kind) {
    case BlockKind.table:
      return block.columns.length;
    case BlockKind.fields:
      return FIELD_COLUMNS;
    case BlockKind.row:
      return sumOf(block.cells.map(columnsOfCell)) + block.cells.length - 1;
    default:
      return 1;
  }
}

/** A column that is left over goes to the cell whose share lacks most. */
function countsOf(row: Row, columns: number): number[] {
  const counts = row.cells.map(columnsOfCell);
  for (let free = columns - sumOf(counts); free > 0; free -= 1) {
    const lacks = counts.map((count, index) => (row.cells[index]?.share ?? 0) * columns - count);
    const poorest = lacks.indexOf(Math.max(...lacks));
    counts[poorest] = (counts[poorest] ?? 0) + 1;
  }
  return counts;
}

/** Shares the columns of a span among the cells of a row, with one empty column between two cells. */
export function spansOf(row: Row, span: Span): Span[] {
  const columns = span.to - span.from + 1 - (row.cells.length - 1);
  let next = span.from;
  const spanOf = (count: number): Span => {
    const from = next;
    next += count + 1;
    return { from, to: from + count - 1 };
  };
  return countsOf(row, columns).map(spanOf);
}

type Measuring = { widths: number[]; theme: Theme };

function widen(measuring: Measuring, column: number, width: number): void {
  measuring.widths[column - 1] = Math.max(measuring.widths[column - 1] ?? 0, width);
}

function measure(block: Block, span: Span, measuring: Measuring): void {
  if (block.kind === BlockKind.table) {
    block.columns.forEach((column, index) => {
      widen(measuring, span.from + index, column.weight + PADDING);
    });
  }
  if (block.kind === BlockKind.fields) {
    for (const field of block.rows) {
      const value = shownTextOf(field.cell, measuring.theme).length + PADDING;
      widen(measuring, span.from, Math.min(WIDEST_FIELD, field.label.length + PADDING));
      widen(measuring, span.from + 1, Math.max(NARROWEST_VALUE, Math.min(WIDEST_FIELD, value)));
    }
  }
  if (block.kind === BlockKind.row) {
    spansOf(block, span).forEach((inner, index) => {
      if (index > 0) {
        widen(measuring, inner.from - 1, GAP_WIDTH);
      }
      for (const child of block.cells[index]?.blocks ?? []) {
        measure(child, inner, measuring);
      }
    });
  }
}

const holdsTable = (block: Block): boolean =>
  block.kind === BlockKind.table ||
  (block.kind === BlockKind.row && block.cells.some((cell) => cell.blocks.some(holdsTable)));

/** The widths of the columns of a sheet. Without a table, the last column fills the page. */
export function columnWidthsOf(blocks: readonly Block[], theme: Theme): number[] {
  const count = Math.max(FIELD_COLUMNS, ...blocks.map(neededColumnsOf));
  const measuring: Measuring = { widths: Array.from({ length: count }, () => 0), theme };
  for (const block of blocks) {
    measure(block, { from: 1, to: count }, measuring);
  }
  const widths = measuring.widths.map((width) => width || DEFAULT_WIDTH);
  if (!blocks.some(holdsTable)) {
    const last = widths.length - 1;
    widths[last] = (widths[last] ?? 0) + Math.max(0, PAGE_WIDTH - sumOf(widths));
  }
  return widths;
}

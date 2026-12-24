// The widths of the columns of a table in Word, which lays out a table of fixed widths only.
import { type Cell, shownTextOf, type Table, type Theme } from "@de-braighter/hexagon-documents";
import { sumOf } from "../measures.ts";

/** Signs; a longer word may break, so it widens no column. */
const LONGEST_WHOLE_WORD = 20;
/** Twips, left and right of the text of a cell. */
const CELL_PADDING = 160;
/** Twips per point of the size of the font, for a wide sign of a bold font without serifs. */
const SIGN_WIDTH = 12.5;
/** A column of numbers or days that needs less than this part of the page keeps its width. */
const FIRM_SHARE = 4;

const longestWordOf = (text: string): number =>
  Math.max(...text.split(/\s+/).map((word) => Math.min(LONGEST_WHOLE_WORD, word.length)));

/** The signs of a cell that must not break: a word of a text, the whole of an amount or a day. */
function unbrokenSignsOf(cell: Cell | undefined, theme: Theme): number {
  if (cell === undefined) {
    return 0;
  }
  const shown = shownTextOf(cell, theme);
  return typeof cell.value === "string" ? longestWordOf(shown) : shown.length;
}

/** The width below which a column breaks a short word, an amount or a day. */
function leastWidthsOf(table: Table, theme: Theme): number[] {
  const signsOf = (index: number): number =>
    Math.max(
      longestWordOf(table.columns[index]?.label ?? ""),
      index === 0 && table.totals ? longestWordOf(table.totalLabel) : 0,
      unbrokenSignsOf(table.totals?.[index], theme),
      ...table.rows.map((row) => unbrokenSignsOf(row[index], theme)),
    );
  return table.columns.map((_, index) => CELL_PADDING + SIGN_WIDTH * theme.size * signsOf(index));
}

/**
 * The widths of a table that needs more than the page has. Texts give way first, since a broken
 * amount or day misleads more than a broken word.
 */
function narrowedWidths(table: Table, least: readonly number[], width: number): number[] {
  const needed = sumOf(least);
  const isFirm = (size: number, index: number): boolean =>
    table.rows.every((row) => typeof row[index]?.value !== "string") && size < width / FIRM_SHARE;
  const firm = least.map(isFirm);
  const kept = sumOf(least.filter((_, index) => firm[index]));
  const soft = needed - kept;
  if (soft > 0 && width - kept > soft / 2) {
    return least.map((size, index) => Math.floor(firm[index] ? size : ((width - kept) * size) / soft));
  }
  return least.map((size) => Math.floor((width * size) / needed));
}

type Sharing = { open: readonly number[]; room: number; sizes: readonly number[] };

/**
 * The widths of a table that the page has room for: a column whose share by weight is below its
 * least keeps the least, and the others share what is left.
 */
function sharedWidths(table: Table, least: readonly number[], sharing: Sharing): number[] {
  const { open, room, sizes } = sharing;
  const weightOf = (index: number): number => table.columns[index]?.weight ?? 0;
  const weights = sumOf(open.map(weightOf));
  const shareOf = (index: number): number => (room * weightOf(index)) / weights;
  const narrow = open.filter((index) => shareOf(index) < (least[index] ?? 0));
  if (narrow.length === 0) {
    return sizes.map((size, index) => Math.floor(open.includes(index) ? shareOf(index) : size));
  }
  return sharedWidths(table, least, {
    open: open.filter((index) => !narrow.includes(index)),
    room: room - sumOf(narrow.map((index) => least[index] ?? 0)),
    sizes,
  });
}

/** No short word, amount or day breaks while the page has room; the rest goes by weight. */
export function columnWidthsOf(table: Table, width: number, theme: Theme): number[] {
  const least = leastWidthsOf(table, theme);
  if (sumOf(least) >= width) {
    return narrowedWidths(table, least, width);
  }
  const open = table.columns.map((_, index) => index);
  return sharedWidths(table, least, { open, room: width, sizes: least });
}

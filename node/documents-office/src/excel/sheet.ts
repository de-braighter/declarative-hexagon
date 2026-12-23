// The sheet that the blocks of a document are drawn on, and where the next one goes.
import type { Theme } from "@de-braighter/hexagon-documents";
import type ExcelJS from "exceljs";
import { sumOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { HIGHEST_ROW } from "./limits.ts";

/**
 * `row` is the row that the next block starts in, counted from 1; drawing a block moves it on.
 * `tables` counts the tables of the sheet that stand in no row of blocks.
 */
export type Drawing = {
  book: ExcelJS.Workbook;
  sheet: ExcelJS.Worksheet;
  theme: Theme;
  widths: readonly number[];
  tables: number;
  row: number;
};

export type FontLook = Partial<ExcelJS.Font>;

/** Excel shows a text a tenth wider than its count of characters, per point of the default size. */
const POINTS_PER_CHARACTER = 10;
/** A word that wraps leaves room behind it. */
const FILLED_SHARE = 0.9;
/** The height of a line, as a multiple of the size of its font. */
const LINE_HEIGHT = 1.4;

export const fontOf = (drawing: Drawing, look: FontLook = {}): FontLook => ({
  name: drawing.theme.font,
  size: drawing.theme.size,
  ...look,
});

export const widthOfSpan = (drawing: Drawing, span: Span): number =>
  sumOf(drawing.widths.slice(span.from - 1, span.to));

/** Makes the current row at least this high, in points. */
export function raiseRow(drawing: Drawing, height: number): void {
  const row = drawing.sheet.getRow(drawing.row);
  row.height = Math.max(row.height ?? 0, height);
}

/** Excel does not fit the height of merged cells itself, so the height is reckoned from the text. */
export function heightOfText(drawing: Drawing, text: string, span: Span, size: number): number {
  const characters = (widthOfSpan(drawing, span) * POINTS_PER_CHARACTER * FILLED_SHARE) / size;
  const linesOf = (line: string): number => Math.max(1, Math.ceil(line.length / characters));
  return sumOf(text.split("\n").map(linesOf)) * size * LINE_HEIGHT;
}

export const fitsOneRow = (drawing: Drawing, text: string, span: Span, size: number): boolean =>
  heightOfText(drawing, text, span, size) <= HIGHEST_ROW;

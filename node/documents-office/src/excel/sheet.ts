// The sheet that the blocks of a document are drawn on, and where the next one goes.
import type { Theme } from "@de-braighter/hexagon-documents";
import type ExcelJS from "exceljs";
import { sumOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { HIGHEST_ROW, HIGHEST_ROW_OF_EXCEL } from "./limits.ts";

/**
 * `row` is the row that the next block starts in, counted from 1; drawing a block moves it on.
 * `tables` counts the tables of the sheet that stand in no row of blocks, and `depth` the rows of
 * blocks around the block that is drawn. `breaks` holds the rows that a page ends after.
 */
export type Drawing = {
  book: ExcelJS.Workbook;
  sheet: ExcelJS.Worksheet;
  theme: Theme;
  widths: readonly number[];
  tables: number;
  depth: number;
  breaks: Set<number>;
  row: number;
};

export type FontLook = Partial<ExcelJS.Font>;

/** Excel counts the width of a column in characters of a font of 10 points. */
const POINTS_PER_CHARACTER = 10;
/** A word that wraps leaves room behind it. */
const FILLED_SHARE = 0.9;
/** The height of a line, as a multiple of the size of its font. */
const LINE_HEIGHT = 1.4;

/** Excel names a colour with its opacity in front. */
export const opaqueColorOf = (color: string) => ({ argb: `FF${color}` });

export const fontOf = (drawing: Drawing, look: FontLook = {}): FontLook => ({
  name: drawing.theme.font,
  size: drawing.theme.size,
  ...look,
});

export const widthOfSpan = (drawing: Drawing, span: Span): number =>
  sumOf(drawing.widths.slice(span.from - 1, span.to));

/** Makes the current row at least this high, in points, and no higher than Excel shows a row. */
export function raiseRow(drawing: Drawing, height: number): void {
  const row = drawing.sheet.getRow(drawing.row);
  row.height = Math.min(HIGHEST_ROW_OF_EXCEL, Math.max(row.height ?? 0, height));
}

/** Excel does not fit the height of merged cells itself, so the height is reckoned from the text. */
export function heightOfText(drawing: Drawing, text: string, span: Span, size: number): number {
  const characters = (widthOfSpan(drawing, span) * POINTS_PER_CHARACTER * FILLED_SHARE) / size;
  const linesOf = (line: string): number => Math.max(1, Math.ceil(line.length / characters));
  return sumOf(text.split("\n").map(linesOf)) * size * LINE_HEIGHT;
}

export const fitsOneRow = (drawing: Drawing, text: string, span: Span, size: number): boolean =>
  heightOfText(drawing, text, span, size) <= HIGHEST_ROW;

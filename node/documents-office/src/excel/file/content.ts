// What one sheet of a file holds, before it is written: rows of cells, pictures, and where a page ends.
import type { Cell, Picture } from "@de-braighter/hexagon-documents";
import type { CellLook, TextRun } from "./styles.ts";

/** What a cell shows: a text, a number or a day, or a formula with the result that it had when it was written. */
export type CellContent = {
  text?: string | readonly TextRun[];
  formula?: string | undefined;
  value?: Cell["value"];
};

/** `mergedInto` is the first of the merged cells that this one belongs to. */
export type SheetCell = {
  content: CellContent;
  look: CellLook;
  mergedInto?: { cell: SheetCell; address: string };
};

export type SheetRow = { height?: number; cells: Map<number, SheetCell> };

/** `edge` is the column, counted from 0, with the fraction of it that lies left of the picture. Measures are pixels. */
export type PlacedPicture = {
  image: Picture["image"];
  edge: number;
  row: number;
  width: number;
  height: number;
};

/** Rows and columns count from 1. `breaks` holds the rows that a page ends after, `repeatedRow` one that each page shows. */
export type Sheet = {
  widths: readonly number[];
  rows: Map<number, SheetRow>;
  breaks: Set<number>;
  repeatedRow?: number;
  pictures: PlacedPicture[];
};

export const emptySheet = (widths: readonly number[]): Sheet => ({
  widths,
  rows: new Map(),
  breaks: new Set(),
  pictures: [],
});

const LETTERS = 26;
const FIRST_LETTER = "A".charCodeAt(0);

/** The name of a column in Excel, such as AB for 28. */
export function lettersOf(column: number): string {
  let letters = "";
  for (let rest = column; rest > 0; rest = Math.floor((rest - 1) / LETTERS)) {
    letters = String.fromCharCode(FIRST_LETTER + ((rest - 1) % LETTERS)) + letters;
  }
  return letters;
}

export const addressOf = (column: number, row: number): string => `${lettersOf(column)}${row}`;

export function rowOf(sheet: Sheet, number: number): SheetRow {
  const row = sheet.rows.get(number) ?? { cells: new Map() };
  sheet.rows.set(number, row);
  return row;
}

export function cellOf(sheet: Sheet, row: number, column: number): SheetCell {
  const { cells } = rowOf(sheet, row);
  const cell = cells.get(column) ?? { content: {}, look: {} };
  cells.set(column, cell);
  return cell;
}

/** Makes the cells of a row between two columns one, with the look of the first. */
export function mergeCells(sheet: Sheet, row: number, from: number, to: number): void {
  const first = { cell: cellOf(sheet, row, from), address: addressOf(from, row) };
  for (let column = from + 1; column <= to; column += 1) {
    cellOf(sheet, row, column).mergedInto = first;
  }
}

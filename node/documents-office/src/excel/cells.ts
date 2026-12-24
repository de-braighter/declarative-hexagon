// One cell of a sheet, and one text across the columns of a span.
import {
  Align,
  type Cell,
  Format,
  isNumeric,
  type Run,
  shownTextOf,
  type Theme,
} from "@de-braighter/hexagon-documents";
import type ExcelJS from "exceljs";
import { plainTextOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { storedText } from "./limits.ts";
import { piecesOf } from "./pieces.ts";
import { type Drawing, type FontLook, fontOf, heightOfText, raiseRow } from "./sheet.ts";

/**
 * Excel's own calendar counts from 1900 with a leap day that never was, so an earlier day has no
 * right number there.
 */
const FIRST_RIGHT_DAY = Date.UTC(1900, 2, 1);
/** Built-in format 14, which Excel shows in the reader's locale. */
const DAY_FORMAT = "mm-dd-yy";

/** A quotation mark ends the text of a format, so one of the currency is written outside of it. */
const quotedText = (text: string): string => `"${text.replaceAll('"', '"\\""')}"`;

function numberFormatOf(format: Format, theme: Theme): string {
  const formats: Record<Format, string> = {
    [Format.text]: "@",
    [Format.int]: "#,##0",
    [Format.number]: "#,##0.00",
    [Format.money]: `${quotedText(theme.currency)} #,##0.00`,
    [Format.percent]: "0.0%",
    [Format.date]: DAY_FORMAT,
  };
  return formats[format];
}

const isEarlyDay = (cell: Cell): boolean =>
  cell.value instanceof Date && cell.value.getTime() < FIRST_RIGHT_DAY;

/** `first` is the column that the table of the cell starts in, which a formula counts from. */
function formulaOf(drawing: Drawing, cell: Cell, first: number): string | undefined {
  const partOf = (part: string | { col: number }): string =>
    typeof part === "string" ? part : `${drawing.sheet.getColumn(first + part.col).letter}${drawing.row}`;
  return cell.formula?.map(partOf).join("");
}

function storedValueOf(drawing: Drawing, cell: Cell, first: number): ExcelJS.CellValue {
  const formula = formulaOf(drawing, cell, first);
  if (formula !== undefined) {
    return cell.value === undefined ? { formula } : { formula, result: cell.value };
  }
  if (typeof cell.value === "boolean") {
    return shownTextOf(cell, drawing.theme);
  }
  return typeof cell.value === "string" ? storedText(cell.value) : (cell.value ?? null);
}

/** Writes a cell into a column of the current row. A day that Excel cannot count is written as text. */
export function putCell(
  drawing: Drawing,
  column: number,
  given: Cell,
  look: FontLook = {},
  first = 1,
): ExcelJS.Cell {
  const cell: Cell = isEarlyDay(given)
    ? { value: shownTextOf(given, drawing.theme), format: Format.text }
    : given;
  const target = drawing.sheet.getCell(drawing.row, column);
  target.value = storedValueOf(drawing, cell, first);
  target.numFmt = numberFormatOf(cell.format, drawing.theme);
  target.font = fontOf(drawing, look);
  target.alignment = {
    vertical: "top",
    wrapText: cell.format === Format.text,
    horizontal: isNumeric(cell) ? Align.right : Align.left,
  };
  return target;
}

export type TextLook = { font?: FontLook; align?: Align };

function fontOfRun(drawing: Drawing, run: Run, look: FontLook): FontLook {
  const bold = run.bold ?? look.bold;
  return fontOf(drawing, {
    ...look,
    ...(bold !== undefined && { bold }),
    ...(run.italic !== undefined && { italic: run.italic }),
  });
}

/**
 * Writes runs across the columns of a span and moves to the next row. A text too tall for one row
 * takes several.
 */
export function putText(drawing: Drawing, runs: Run[], span: Span, look: TextLook = {}): void {
  const size = look.font?.size ?? drawing.theme.size;
  const pieces = piecesOf(drawing, runs, span, size);
  for (const piece of pieces) {
    putPiece(drawing, piece, span, look);
  }
}

function putPiece(drawing: Drawing, runs: Run[], span: Span, look: TextLook): void {
  const font = look.font ?? {};
  const size = font.size ?? drawing.theme.size;
  if (span.to > span.from) {
    drawing.sheet.mergeCells(drawing.row, span.from, drawing.row, span.to);
  }
  const target = drawing.sheet.getCell(drawing.row, span.from);
  target.value = {
    richText: runs.map((run) => ({ text: storedText(run.text), font: fontOfRun(drawing, run, font) })),
  };
  target.alignment = { wrapText: true, vertical: "top", horizontal: look.align ?? Align.left };
  raiseRow(drawing, heightOfText(drawing, plainTextOf(runs), span, size));
  drawing.row += 1;
}

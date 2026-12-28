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
import { plainTextOf } from "../measures.ts";
import type { Span } from "./columns.ts";
import { addressOf, type CellContent, cellOf, mergeCells } from "./file/content.ts";
import type { CellLook, Font } from "./file/styles.ts";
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
    typeof part === "string" ? part : addressOf(first + part.col, drawing.row);
  return cell.formula?.map(partOf).join("");
}

function contentOf(drawing: Drawing, cell: Cell, first: number): CellContent {
  const { value } = cell;
  const formula = formulaOf(drawing, cell, first);
  if (formula !== undefined) {
    return { formula, value };
  }
  if (typeof value === "boolean") {
    return { text: shownTextOf(cell, drawing.theme) };
  }
  return typeof value === "string" ? { text: storedText(value) } : { value };
}

/**
 * Writes a cell into a column of the current row, with parts of its look changed. A day that Excel cannot count is
 * written as text.
 */
export function putCell(
  drawing: Drawing,
  column: number,
  given: Cell,
  look: Partial<CellLook> = {},
  first = 1,
): void {
  const cell: Cell = isEarlyDay(given)
    ? { value: shownTextOf(given, drawing.theme), format: Format.text }
    : given;
  const target = cellOf(drawing.sheet, drawing.row, column);
  target.content = contentOf(drawing, cell, first);
  target.look = {
    format: numberFormatOf(cell.format, drawing.theme),
    font: fontOf(drawing),
    alignment: {
      horizontal: isNumeric(cell) ? Align.right : Align.left,
      isAtTop: true,
      wraps: cell.format === Format.text,
    },
    ...look,
  };
}

export type TextLook = { font?: FontLook; align?: Align };

function fontOfRun(drawing: Drawing, run: Run, look: FontLook): Font {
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
    mergeCells(drawing.sheet, drawing.row, span.from, span.to);
  }
  const target = cellOf(drawing.sheet, drawing.row, span.from);
  target.content = {
    text: runs.map((run) => ({ text: storedText(run.text), font: fontOfRun(drawing, run, font) })),
  };
  target.look.alignment = { horizontal: look.align ?? Align.left, isAtTop: true, wraps: true };
  raiseRow(drawing, heightOfText(drawing, plainTextOf(runs), span, size));
  drawing.row += 1;
}

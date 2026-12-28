// The fields and the table of a document on a sheet.
import {
  Align,
  type Cell,
  type Fields,
  Format,
  shownTextOf,
  type Table,
} from "@de-braighter/hexagon-documents";
import { LABEL_COLOR, plainTextOf, RULE_COLOR, WHITE } from "../measures.ts";
import { putCell, putText } from "./cells.ts";
import type { Span } from "./columns.ts";
import { cellOf, lettersOf, mergeCells } from "./file/content.ts";
import { piecesOf } from "./pieces.ts";
import { type Drawing, fontOf, heightOfText, raiseRow } from "./sheet.ts";

const textCell = (value: string | undefined): Cell => ({ value, format: Format.text });

/** The text of a value in pieces that each fit one row. Only a text can be too tall. */
function piecesOfValue(drawing: Drawing, cell: Cell, span: Span): string[] {
  const text = shownTextOf(cell, drawing.theme);
  if (typeof cell.value !== "string") {
    return [text];
  }
  return piecesOf(drawing, [{ text }], span, drawing.theme.size).map(plainTextOf);
}

function drawField(drawing: Drawing, field: Fields["rows"][number], span: Span): void {
  const { size } = drawing.theme;
  const label: Span = { from: span.from, to: span.from };
  const value: Span = { from: span.from + 1, to: span.to };
  putCell(drawing, label.from, textCell(field.label), { font: fontOf(drawing, { color: LABEL_COLOR }) });
  if (value.to > value.from) {
    mergeCells(drawing.sheet, drawing.row, value.from, value.to);
  }
  const [first = "", ...others] = piecesOfValue(drawing, field.cell, value);
  const shown = others.length > 0 ? { ...field.cell, value: first } : field.cell;
  putCell(drawing, value.from, shown, {
    alignment: { horizontal: Align.left, isAtTop: true, wraps: true },
  });
  raiseRow(
    drawing,
    Math.max(heightOfText(drawing, field.label, label, size), heightOfText(drawing, first, value, size)),
  );
  drawing.row += 1;
  for (const other of others) {
    putText(drawing, [{ text: other }], value);
  }
}

export function drawFields(drawing: Drawing, fields: Fields, span: Span): void {
  for (const field of fields.rows) {
    drawField(drawing, field, span);
  }
  drawing.row += 1;
}

function drawHead(drawing: Drawing, table: Table, span: Span): void {
  table.columns.forEach((column, index) => {
    putCell(drawing, span.from + index, textCell(column.label), {
      font: fontOf(drawing, { bold: true, color: WHITE }),
      fill: drawing.theme.color,
      alignment: { horizontal: column.numeric ? Align.right : Align.left, isAtTop: false, wraps: false },
    });
  });
  // Excel repeats one range of rows on each page, so only the one table of a sheet gets its head
  // repeated, and not a table beside another block, whose head would stand above the wrong rows.
  if (drawing.tables === 1 && drawing.depth === 0) {
    drawing.sheet.repeatedRow = drawing.row;
  }
  drawing.row += 1;
}

/**
 * Excel fits the height of a row to its text itself, unless a block beside the table has set the
 * height. Only then does a text that wraps set it, or Excel would cut the text off.
 */
function raiseRowForTexts(drawing: Drawing, row: readonly Cell[], span: Span): void {
  if (drawing.sheet.rows.get(drawing.row)?.height === undefined) {
    return;
  }
  const { size } = drawing.theme;
  const heightOf = (cell: Cell, index: number): number => {
    const column = span.from + index;
    const text = typeof cell.value === "string" ? cell.value : "";
    return heightOfText(drawing, text, { from: column, to: column }, size);
  };
  raiseRow(drawing, Math.max(...row.map(heightOf)));
}

function drawRows(drawing: Drawing, table: Table, span: Span): void {
  for (const row of table.rows) {
    row.forEach((cell, index) => {
      putCell(drawing, span.from + index, cell, { lineBelow: RULE_COLOR }, span.from);
    });
    raiseRowForTexts(drawing, row, span);
    drawing.row += 1;
  }
}

/** `firstRow` is the first row of the body, which a sum of a column starts at. */
function drawTotals(drawing: Drawing, table: Table, span: Span, firstRow: number): void {
  const look = { font: fontOf(drawing, { bold: true }), lineAbove: drawing.theme.color };
  table.totals?.forEach((total, index) => {
    const column = span.from + index;
    const label = textCell(index === 0 ? table.totalLabel : undefined);
    putCell(drawing, column, total ?? label, look, span.from);
    if (total?.sum && table.rows.length > 0) {
      const letters = lettersOf(column);
      const formula = `SUM(${letters}${firstRow}:${letters}${drawing.row - 1})`;
      cellOf(drawing.sheet, drawing.row, column).content = { formula, value: total.value };
    }
  });
  drawing.row += 1;
}

export function drawTable(drawing: Drawing, table: Table, span: Span): void {
  drawHead(drawing, table, span);
  const firstRow = drawing.row;
  drawRows(drawing, table, span);
  if (table.totals) {
    drawTotals(drawing, table, span, firstRow);
  }
  drawing.row += 1;
}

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
import { piecesOf } from "./pieces.ts";
import { type Drawing, heightOfText, opaqueColorOf, raiseRow } from "./sheet.ts";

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
  putCell(drawing, label.from, textCell(field.label), { color: opaqueColorOf(LABEL_COLOR) });
  if (value.to > value.from) {
    drawing.sheet.mergeCells(drawing.row, value.from, drawing.row, value.to);
  }
  const [first = "", ...others] = piecesOfValue(drawing, field.cell, value);
  const shown = others.length > 0 ? { ...field.cell, value: first } : field.cell;
  putCell(drawing, value.from, shown).alignment = { horizontal: Align.left, vertical: "top", wrapText: true };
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
    const cell = putCell(drawing, span.from + index, textCell(column.label), {
      bold: true,
      color: opaqueColorOf(WHITE),
    });
    cell.fill = { type: "pattern", pattern: "solid", fgColor: opaqueColorOf(drawing.theme.color) };
    cell.alignment = { horizontal: column.numeric ? Align.right : Align.left };
  });
  // Excel repeats one range of rows on each page, so only the one table of a sheet gets its head
  // repeated, and not a table beside another block, whose head would stand above the wrong rows.
  if (drawing.tables === 1 && drawing.depth === 0) {
    drawing.sheet.pageSetup.printTitlesRow = `${drawing.row}:${drawing.row}`;
  }
  drawing.row += 1;
}

/**
 * Excel fits the height of a row to its text itself, unless a block beside the table has set the
 * height. Only then does a text that wraps set it, or Excel would cut the text off.
 */
function raiseRowForTexts(drawing: Drawing, row: readonly Cell[], span: Span): void {
  if (drawing.sheet.getRow(drawing.row).height === undefined) {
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
  const rule = { bottom: { style: "thin", color: opaqueColorOf(RULE_COLOR) } } as const;
  for (const row of table.rows) {
    row.forEach((cell, index) => {
      putCell(drawing, span.from + index, cell, {}, span.from).border = rule;
    });
    raiseRowForTexts(drawing, row, span);
    drawing.row += 1;
  }
}

/** `firstRow` is the first row of the body, which a sum of a column starts at. */
function drawTotals(drawing: Drawing, table: Table, span: Span, firstRow: number): void {
  const line = { top: { style: "medium", color: opaqueColorOf(drawing.theme.color) } } as const;
  const bold = { bold: true };
  table.totals?.forEach((total, index) => {
    const column = span.from + index;
    const label = textCell(index === 0 ? table.totalLabel : undefined);
    const cell = putCell(drawing, column, total ?? label, bold, span.from);
    if (total?.sum && table.rows.length > 0) {
      const { letter } = drawing.sheet.getColumn(column);
      const formula = `SUM(${letter}${firstRow}:${letter}${drawing.row - 1})`;
      cell.value = total.value === undefined ? { formula } : { formula, result: total.value };
    }
    cell.border = line;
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

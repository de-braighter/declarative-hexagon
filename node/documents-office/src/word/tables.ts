// The fields and the table of a document in Word.
import { type Cell, type Fields, shownTextOf, type Table, type Theme } from "@de-braighter/hexagon-documents";
import { type Paragraph, TableRow, type Table as WordTable } from "docx";
import { LABEL_COLOR, WHITE } from "../measures.ts";
import { columnWidthsOf } from "./column-widths.ts";
import { cellOfText, gridOf } from "./grid.ts";

/** Signs; the lines of a row taller than a page vanish unless the row may break. */
const LONGEST_WHOLE_CELL = 500;
/** The part of the width that the labels of fields take at least, and at most. */
const LEAST_LABEL_SHARE = 0.28;
const MOST_LABEL_SHARE = 0.5;
/** Twips per point of the size of the font, for a sign of a label. */
const LABEL_SIGN_WIDTH = 12;

type Written = (Paragraph | WordTable)[];

/** Word calls a table without a row damaged, so fields without an entry write nothing. */
export function fieldsOf(fields: Fields, width: number, theme: Theme): Written {
  if (fields.rows.length === 0) {
    return [];
  }
  const widest = Math.max(
    width * LEAST_LABEL_SHARE,
    ...fields.rows.map((row) => row.label.length * theme.size * LABEL_SIGN_WIDTH),
  );
  const label = Math.round(Math.min(width * MOST_LABEL_SHARE, widest));
  const value = width - label;
  const rowOf = (field: Fields["rows"][number]): TableRow =>
    new TableRow({
      cantSplit: true,
      children: [
        cellOfText(field.label, label, { run: { color: LABEL_COLOR } }),
        cellOfText(shownTextOf(field.cell, theme), value),
      ],
    });
  return gridOf([label, value], fields.rows.map(rowOf), false);
}

type Columns = { table: Table; sizes: readonly number[]; theme: Theme };

const sizeAt = (columns: Columns, index: number): number => columns.sizes[index] ?? 0;
const isRight = (columns: Columns, index: number): boolean => columns.table.columns[index]?.numeric ?? false;

function headRowOf(columns: Columns): TableRow {
  const run = { bold: true, color: WHITE };
  const fill = columns.theme.color;
  return new TableRow({
    tableHeader: true,
    cantSplit: true,
    children: columns.table.columns.map((column, index) =>
      cellOfText(column.label, sizeAt(columns, index), { right: isRight(columns, index), fill, run }),
    ),
  });
}

function bodyRowOf(columns: Columns, row: readonly Cell[]): TableRow {
  const texts = row.map((cell) => shownTextOf(cell, columns.theme));
  return new TableRow({
    cantSplit: texts.every((text) => text.length < LONGEST_WHOLE_CELL),
    children: texts.map((text, index) =>
      cellOfText(text, sizeAt(columns, index), { right: isRight(columns, index) }),
    ),
  });
}

function totalRowOf(columns: Columns, totals: readonly (Cell | undefined)[]): TableRow {
  const { table, theme } = columns;
  const textOf = (cell: Cell | undefined, index: number): string => {
    if (cell) {
      return shownTextOf(cell, theme);
    }
    return index === 0 ? table.totalLabel : "";
  };
  const look = { line: theme.color, run: { bold: true } };
  return new TableRow({
    cantSplit: true,
    children: totals.map((cell, index) =>
      cellOfText(textOf(cell, index), sizeAt(columns, index), { ...look, right: isRight(columns, index) }),
    ),
  });
}

export function tableOf(table: Table, width: number, theme: Theme): Written {
  if (table.columns.length === 0) {
    return [];
  }
  const columns: Columns = { table, sizes: columnWidthsOf(table, width, theme), theme };
  const rows = [
    headRowOf(columns),
    ...table.rows.map((row) => bodyRowOf(columns, row)),
    ...(table.totals ? [totalRowOf(columns, table.totals)] : []),
  ];
  return gridOf([...columns.sizes], rows, true);
}

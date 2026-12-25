// The fields and the table of a document as tables of a page.
import { type Cell, type Fields, shownTextOf, type Table, type Theme } from "@de-braighter/hexagon-documents";
import { markupTextOf } from "./escape.ts";

const shownOf = (cell: Cell, theme: Theme): string => markupTextOf(shownTextOf(cell, theme));

export function fieldsOf(fields: Fields, theme: Theme): string {
  const fieldRowOf = (field: Fields["rows"][number]): string =>
    `<tr><th scope="row">${markupTextOf(field.label)}</th><td>${shownOf(field.cell, theme)}</td></tr>`;
  return `<table class="fields">\n${fields.rows.map(fieldRowOf).join("\n")}\n</table>`;
}

const numericClassOf = (table: Table, index: number): string =>
  table.columns[index]?.numeric === true ? ' class="is-numeric"' : "";

function headOf(table: Table): string {
  const cellOf = (column: Table["columns"][number], index: number): string =>
    `<th scope="col"${numericClassOf(table, index)}>${markupTextOf(column.label)}</th>`;
  return `<thead><tr>${table.columns.map(cellOf).join("")}</tr></thead>`;
}

function bodyOf(table: Table, theme: Theme): string {
  const cellOf = (cell: Cell, index: number): string =>
    `<td${numericClassOf(table, index)}>${shownOf(cell, theme)}</td>`;
  const bodyRowOf = (row: readonly Cell[]): string => `<tr>${row.map(cellOf).join("")}</tr>`;
  return `<tbody>\n${table.rows.map(bodyRowOf).join("\n")}\n</tbody>`;
}

/** The word for the total stands in the first column, where that column holds no total of its own. */
function footOf(table: Table, totals: readonly (Cell | undefined)[], theme: Theme): string {
  const textOf = (total: Cell | undefined, index: number): string => {
    if (total !== undefined) {
      return shownOf(total, theme);
    }
    return index === 0 ? markupTextOf(table.totalLabel) : "";
  };
  const cellOf = (_: unknown, index: number): string =>
    `<td${numericClassOf(table, index)}>${textOf(totals[index], index)}</td>`;
  return `<tfoot><tr>${table.columns.map(cellOf).join("")}</tr></tfoot>`;
}

export function tableOf(table: Table, theme: Theme): string {
  const parts = [headOf(table), bodyOf(table, theme)];
  if (table.totals !== undefined) {
    parts.push(footOf(table, table.totals, theme));
  }
  return `<table class="data">\n${parts.join("\n")}\n</table>`;
}

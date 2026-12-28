// The rows, the columns and the page breaks of a sheet as XML.
import { addressOf, type CellContent, type Sheet, type SheetCell, type SheetRow } from "./content.ts";
import { lookNumberOf, type Styles, textNumberOf } from "./styles.ts";
import { markupOf } from "./xml.ts";

/** The number of 1 January 1970 in the calendar of Excel. */
const FIRST_DAY = 25569;
const MILLISECONDS_PER_DAY = 86_400_000;
/** A column of this width is one that nothing is said about. */
const UNSAID_WIDTH = 9;
const LAST_COLUMN = 16838;

type Numbers = readonly [number, ...number[]];

/** Numbers in their order, or nothing where there is none. */
function sorted(numbers: Iterable<number>): Numbers | undefined {
  const [first, ...others] = [...numbers].sort((one, other) => one - other);
  return first === undefined ? undefined : [first, ...others];
}

const lastOf = (numbers: Numbers): number => numbers.at(-1) ?? numbers[0];

function valueXmlOf(value: CellContent["value"]): string {
  if (value === undefined || value === null) {
    return "";
  }
  if (value instanceof Date) {
    return `<v>${value.getTime() / MILLISECONDS_PER_DAY + FIRST_DAY}</v>`;
  }
  return `<v>${typeof value === "string" ? markupOf(value) : Number(value)}</v>`;
}

function resultTypeOf(result: CellContent["value"]): string {
  if (typeof result === "string") {
    return ' t="str"';
  }
  return typeof result === "boolean" ? ' t="b"' : "";
}

function cellXmlOf(address: string, cell: SheetCell, styles: Styles): string {
  const { text, formula, value } = cell.content;
  const start = `<c r="${address}" s="${lookNumberOf(styles, (cell.mergedInto?.cell ?? cell).look)}"`;
  if (cell.mergedInto !== undefined) {
    return `${start}/>`;
  }
  if (text !== undefined) {
    return `${start} t="s"><v>${textNumberOf(styles, text)}</v></c>`;
  }
  if (formula !== undefined) {
    return `${start}${resultTypeOf(value)}><f>${markupOf(formula)}</f>${valueXmlOf(value)}</c>`;
  }
  const xml = valueXmlOf(value);
  return xml === "" ? `${start}/>` : `${start}>${xml}</c>`;
}

function rowXmlOf(number: number, { height, cells }: SheetRow, styles: Styles): string {
  const columns = sorted(cells.keys());
  if (height === undefined && columns === undefined) {
    return "";
  }
  const heightXml = height === undefined ? "" : ` ht="${height}" customHeight="1"`;
  const spans = columns === undefined ? "" : ` spans="${columns[0]}:${lastOf(columns)}"`;
  const start = `<row r="${number}"${heightXml}${spans} x14ac:dyDescent="0.25"`;
  if (columns === undefined) {
    return `${start}/>`;
  }
  const inner = columns.map((column) => {
    const cell = cells.get(column);
    return cell === undefined ? "" : cellXmlOf(addressOf(column, number), cell, styles);
  });
  return `${start}>${inner.join("")}</row>`;
}

/** The last of the merged cells of each group, by the first. */
function mergesOf(rows: readonly (readonly [number, SheetRow])[]): Map<string, string> {
  const lastByFirst = new Map<string, string>();
  for (const [number, { cells }] of rows) {
    for (const [column, { mergedInto }] of [...cells].sort(([one], [other]) => one - other)) {
      if (mergedInto !== undefined) {
        lastByFirst.set(mergedInto.address, addressOf(column, number));
      }
    }
  }
  return lastByFirst;
}

/** The rows of the sheet with their cells, and after them the merged ones. */
export function cellsXmlOf(sheet: Sheet, styles: Styles): string {
  if (sheet.rows.size === 0) {
    return "<sheetData/>";
  }
  const rows = [...sheet.rows].sort(([one], [other]) => one - other);
  const data = rows.map(([number, row]) => rowXmlOf(number, row, styles)).join("");
  const merges = [...mergesOf(rows)].map(([first, last]) => `<mergeCell ref="${first}:${last}"/>`);
  const merged =
    merges.length > 0 ? `<mergeCells count="${merges.length}">${merges.join("")}</mergeCells>` : "";
  return `<sheetData>${data}</sheetData>${merged}`;
}

/** The first and the last cell of a sheet, as one text. A row may hold a picture alone. */
export function dimensionOf({ rows }: Sheet): string {
  const numbers = sorted(rows.keys()) ?? [1];
  const columns = sorted(new Set([...rows.values()].flatMap(({ cells }) => [...cells.keys()]))) ?? [1];
  return `${addressOf(columns[0], numbers[0])}:${addressOf(lastOf(columns), lastOf(numbers))}`;
}

/** The widths of the columns; neighbours of one width are named once. */
export function columnsXmlOf({ widths }: Sheet): string {
  const groups: { first: number; last: number; width: number }[] = [];
  widths.forEach((width, index) => {
    const group = groups.at(-1);
    if (group?.width === width) {
      group.last = index + 1;
    } else {
      groups.push({ first: index + 1, last: index + 1, width });
    }
  });
  const xml = groups
    .filter(({ width }) => width !== UNSAID_WIDTH)
    .map(({ first, last, width }) => `<col min="${first}" max="${last}" width="${width}" customWidth="1"/>`);
  return xml.length > 0 ? `<cols>${xml.join("")}</cols>` : "";
}

export function breaksXmlOf({ breaks }: Sheet): string {
  if (breaks.size === 0) {
    return "";
  }
  const xml = [...breaks].map((row) => `<brk id="${row}" max="${LAST_COLUMN}" man="1"/>`).join("");
  return `<rowBreaks count="${breaks.size}" manualBreakCount="${breaks.size}">${xml}</rowBreaks>`;
}

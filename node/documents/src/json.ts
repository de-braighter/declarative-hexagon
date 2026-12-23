// The document model as JSON, the form in which it leaves TypeScript: an implementation in another
// language builds the same value, and schema/document-model.schema.json describes it.
// A day is its ISO text, an image its bytes in base64, and a column without a total holds null.
import {
  BlockKind,
  type Align,
  type Band,
  type Block,
  type Cell,
  type DocumentModel,
  type Field,
  type Image,
  type RowCell,
} from "./model.ts";

/** Of every browser and of Node.js; declared here so that the module needs the types of neither. */
declare function btoa(binary: string): string;

type Json = null | boolean | number | string | Json[] | { [key: string]: Json };

const ISO_DAY_LENGTH = "2026-12-21".length;
const MIDNIGHT = "T00:00:00.000Z";
/** Bytes per call, below the argument limit of every engine. */
const BASE64_CHUNK = 0x8000;

/** A day without a time is `2026-12-21`; any other moment keeps its time in UTC. */
function dayOf(moment: Date): string {
  const iso = moment.toISOString();
  return iso.endsWith(MIDNIGHT) ? iso.slice(0, ISO_DAY_LENGTH) : iso;
}

function base64Of(bytes: Uint8Array): string {
  let binary = "";
  for (let start = 0; start < bytes.length; start += BASE64_CHUNK) {
    binary += String.fromCharCode(...bytes.subarray(start, start + BASE64_CHUNK));
  }
  return btoa(binary);
}

const jsonOfCell = (cell: Cell): Json => ({
  value: cell.value instanceof Date ? dayOf(cell.value) : (cell.value ?? null),
  format: cell.format,
  ...(cell.formula && {
    formula: cell.formula.map((part) => (typeof part === "string" ? part : { col: part.col })),
  }),
  ...(cell.sum && { sum: true }),
});

const jsonOfImage = (image: Image): Json => ({
  type: image.type,
  width: image.width,
  height: image.height,
  data: base64Of(image.data),
});

const jsonOfTotal = (total: Cell | undefined): Json => (total ? jsonOfCell(total) : null);

function jsonOfBlock(block: Block): Json {
  const align: { align?: Align } = "align" in block && block.align ? { align: block.align } : {};
  switch (block.kind) {
    case BlockKind.heading:
      return { kind: block.kind, level: block.level, runs: block.runs, ...align };
    case BlockKind.paragraph:
      return { kind: block.kind, runs: block.runs, ...align };
    case BlockKind.image:
      return { kind: block.kind, image: jsonOfImage(block.image), mm: block.mm, ...align };
    case BlockKind.row:
      return { kind: block.kind, cells: block.cells.map(jsonOfRowCell) };
    case BlockKind.list:
      return { kind: block.kind, ordered: block.ordered, items: block.items };
    case BlockKind.fields:
      return { kind: block.kind, rows: block.rows.map(jsonOfField) };
    case BlockKind.table:
      return {
        kind: block.kind,
        columns: block.columns,
        rows: block.rows.map((row) => row.map(jsonOfCell)),
        ...(block.totals && { totals: block.totals.map(jsonOfTotal) }),
        totalLabel: block.totalLabel,
      };
    case BlockKind.pagebreak:
      return { kind: block.kind };
  }
}

function jsonOfRowCell(cell: RowCell): Json {
  return { share: cell.share, blocks: cell.blocks.map(jsonOfBlock) };
}

function jsonOfField(field: Field): Json {
  return { label: field.label, cell: jsonOfCell(field.cell) };
}

const jsonOfBand = (band: Band): Json => ({
  first: band.first.map(jsonOfBlock),
  rest: band.rest.map(jsonOfBlock),
});

/** The model as a value that `JSON.stringify` writes whole. */
export function jsonOf(doc: DocumentModel): Json {
  return {
    title: doc.title,
    theme: { ...doc.theme },
    page: { ...doc.page, margin: { ...doc.page.margin } },
    header: jsonOfBand(doc.header),
    footer: jsonOfBand(doc.footer),
    blocks: doc.blocks.map(jsonOfBlock),
  };
}

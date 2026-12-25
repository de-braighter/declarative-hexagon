// The blocks of a document as the elements of a page.
import {
  type Align,
  type Block,
  BlockKind,
  ImageType,
  type List,
  type Picture,
  type Row,
  type Run,
  type Theme,
} from "@de-braighter/hexagon-documents";
import { base64Of } from "./base64.ts";
import { lengthOf, markupTextOf } from "./escape.ts";
import { fieldsOf, tableOf } from "./tables.ts";

/** A page of HTML is one page, so each page field of a header or a footer reads 1. */
const ONLY_PAGE = "1";
const DEEPEST_HEADING = 6;
/** The share of a cell of a row as a whole number, which every runtime writes alike. */
const SHARE_PARTS = 10_000;
const MEDIA_TYPES = { [ImageType.png]: "image/png", [ImageType.jpg]: "image/jpeg" } as const;

function runOf(run: Run): string {
  const text = markupTextOf(run.page === undefined ? run.text : ONLY_PAGE);
  const emphasised = run.italic === true ? `<i>${text}</i>` : text;
  return run.bold === true ? `<b>${emphasised}</b>` : emphasised;
}

const runsOf = (runs: readonly Run[]): string => runs.map(runOf).join("");

const alignClassOf = (align: Align | undefined): string =>
  align === undefined ? "" : ` class="is-${align}"`;

function pictureOf({ image, mm, align }: Picture): string {
  const mediaType = MEDIA_TYPES[image.type];
  if (mediaType === undefined) {
    throw new Error(`a picture of the type "${String(image.type)}" is not PNG or JPEG`);
  }
  const source = `data:${mediaType};base64,${base64Of(image.data)}`;
  const width = lengthOf(mm, "mm", "the width of a picture");
  return `<p${alignClassOf(align)}><img alt="" src="${source}" style="width:${width}"></p>`;
}

function listOf(list: List): string {
  const tag = list.ordered ? "ol" : "ul";
  const items = list.items.map((item) => `<li>${runsOf(item)}</li>`).join("\n");
  return `<${tag}>\n${items}\n</${tag}>`;
}

function rowOf(row: Row, theme: Theme): string {
  const cellOf = (cell: Row["cells"][number]): string => {
    if (!Number.isFinite(cell.share) || cell.share < 0) {
      throw new Error("the share of a cell of a row must be a number that is not below 0");
    }
    return `<div style="flex:${Math.round(cell.share * SHARE_PARTS)} 1 0%">\n${blocksOf(cell.blocks, theme)}\n</div>`;
  };
  return `<div class="row">\n${row.cells.map(cellOf).join("\n")}\n</div>`;
}

function blockOf(block: Block, theme: Theme): string {
  switch (block.kind) {
    case BlockKind.heading: {
      const tag = `h${Math.min(Math.max(Math.trunc(block.level), 1), DEEPEST_HEADING)}`;
      return `<${tag}${alignClassOf(block.align)}>${runsOf(block.runs)}</${tag}>`;
    }
    case BlockKind.paragraph:
      return `<p${alignClassOf(block.align)}>${runsOf(block.runs)}</p>`;
    case BlockKind.image:
      return pictureOf(block);
    case BlockKind.row:
      return rowOf(block, theme);
    case BlockKind.list:
      return listOf(block);
    case BlockKind.fields:
      return fieldsOf(block, theme);
    case BlockKind.table:
      return tableOf(block, theme);
    case BlockKind.pagebreak:
      return '<div class="page-break"></div>';
    default:
      throw new Error(`a page knows no block of the kind "${String((block as { kind: unknown }).kind)}"`);
  }
}

export const blocksOf = (blocks: readonly Block[], theme: Theme): string =>
  blocks.map((block) => blockOf(block, theme)).join("\n");

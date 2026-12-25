// The blocks of a document as the elements of a page.
import {
  Align,
  type Block,
  BlockKind,
  type Heading,
  ImageType,
  type List,
  type Picture,
  type Row,
  type Run,
  type Theme,
} from "@de-braighter/hexagon-documents";
import { base64Of } from "./base64.ts";
import { chosenOf, lengthOf, markupTextOf } from "./escape.ts";
import { fieldsOf, tableOf } from "./tables.ts";

/** A page of HTML is one page, so each page field of a header or a footer reads 1. */
const ONLY_PAGE = "1";
const DEEPEST_HEADING = 6;
/** The share of a cell of a row as a whole number, which every runtime writes alike. */
const SHARE_PARTS = 10_000;
const MEDIA_TYPES = { [ImageType.png]: "image/png", [ImageType.jpg]: "image/jpeg" } as const;
const ALIGN_CLASSES = {
  [Align.left]: ' class="is-left"',
  [Align.center]: ' class="is-center"',
  [Align.right]: ' class="is-right"',
} as const;

function runOf(run: Run): string {
  const text = markupTextOf(run.page === undefined ? run.text : ONLY_PAGE);
  const emphasised = run.italic === true ? `<i>${text}</i>` : text;
  return run.bold === true ? `<b>${emphasised}</b>` : emphasised;
}

const runsOf = (runs: readonly Run[]): string => runs.map(runOf).join("");

/** The class of an alignment. It comes from a closed table, so no value of a model reaches the page. */
const alignClassOf = (align: Align | undefined): string =>
  align === undefined ? "" : chosenOf(ALIGN_CLASSES, align, "the alignment of a block");

function pictureOf({ image, mm, align }: Picture): string {
  const mediaType = chosenOf(MEDIA_TYPES, image.type, "the type of a picture");
  if (!(image.data instanceof Uint8Array)) {
    throw new Error("the data of a picture must be its bytes");
  }
  const source = `data:${mediaType};base64,${base64Of(image.data)}`;
  const width = lengthOf(mm, "mm", "the width of a picture");
  return `<p${alignClassOf(align)}><img alt="" src="${source}" style="width:${width}"></p>`;
}

function headingOf({ level, align, runs }: Heading): string {
  if (!Number.isInteger(level) || level < 1) {
    throw new Error("the level of a heading must be a whole number from 1");
  }
  const tag = `h${Math.min(level, DEEPEST_HEADING)}`;
  return `<${tag}${alignClassOf(align)}>${runsOf(runs)}</${tag}>`;
}

function listOf(list: List): string {
  const tag = list.ordered === true ? "ol" : "ul";
  const items = list.items.map((item) => `<li>${runsOf(item)}</li>`).join("\n");
  return `<${tag}>\n${items}\n</${tag}>`;
}

function sideBySideOf(row: Row, theme: Theme): string {
  const cellOf = (cell: Row["cells"][number]): string => {
    if (typeof cell.share !== "number" || !(cell.share >= 0 && cell.share <= 1)) {
      throw new Error("the share of a cell of a row must be a number from 0 to 1");
    }
    return `<div style="flex:${Math.round(cell.share * SHARE_PARTS)} 1 0%">\n${blocksOf(cell.blocks, theme)}\n</div>`;
  };
  return `<div class="row">\n${row.cells.map(cellOf).join("\n")}\n</div>`;
}

function blockOf(block: Block, theme: Theme): string {
  if (typeof block.kind !== "string") {
    throw new Error("a block of a page must name its kind");
  }
  switch (block.kind) {
    case BlockKind.heading:
      return headingOf(block);
    case BlockKind.paragraph:
      return `<p${alignClassOf(block.align)}>${runsOf(block.runs)}</p>`;
    case BlockKind.image:
      return pictureOf(block);
    case BlockKind.row:
      return sideBySideOf(block, theme);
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

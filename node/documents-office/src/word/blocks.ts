// The blocks of a document as the paragraphs and tables of Word.
import {
  Align,
  type Block,
  BlockKind,
  type Heading,
  type List,
  type Paragraph as ParagraphBlock,
  type Picture,
  type Row,
  type Theme,
} from "@de-braighter/hexagon-documents";
import {
  AlignmentType,
  HeadingLevel,
  ImageRun,
  PageBreak,
  Paragraph,
  Table,
  TableCell,
  TableLayoutType,
  TableRow,
  WidthType,
} from "docx";
import { GAP, MILLIMETRES_PER_INCH, PIXELS_PER_INCH, sumOf } from "../measures.ts";
import { gapOf, NO_LINE } from "./grid.ts";
import { fieldsOf, tableOf } from "./tables.ts";
import { type Look, runsOf } from "./text.ts";
import { TWIPS_PER_INCH, twipsOf } from "./units.ts";

/** What the blocks of one document share. Each list counts anew, so each takes a number of its own. */
export type Draft = { theme: Theme; lists: number };
/** Where a block stands: the width it has in twips, and the look of a header or a footer. */
export type Place = { width: number; small?: Look };

type Written = (Paragraph | Table)[];

export const LIST_OF_POINTS = "ul";
export const LIST_OF_NUMBERS = "ol";
const HEADING_LEVELS = [HeadingLevel.HEADING_1, HeadingLevel.HEADING_2, HeadingLevel.HEADING_3] as const;
const ALIGNMENTS = {
  [Align.left]: AlignmentType.LEFT,
  [Align.center]: AlignmentType.CENTER,
  [Align.right]: AlignmentType.RIGHT,
};
/** Twips after a paragraph, after one of a header or a footer, and after an item of a list. */
const SPACE_AFTER = 160;
const SMALL_SPACE_AFTER = 40;
const SPACE_AFTER_ITEM = 60;
/** Word keeps a height in EMU, 9525 to a pixel, as a whole number of 32 bits. */
const HIGHEST_PICTURE = (2 ** 31 - 1) / 9525;
/** Twips of the paragraph that Word asks for after blocks side by side, and in a cell without a block. */
const THIN_GAP = 20;

const alignmentOf = (align?: Align) => (align ? { alignment: ALIGNMENTS[align] } : {});
const spaceAfter = (place: Place) => ({ after: place.small ? SMALL_SPACE_AFTER : SPACE_AFTER });

function headingOf(block: Heading): Written {
  const heading = HEADING_LEVELS[block.level - 1] ?? HeadingLevel.HEADING_3;
  return [new Paragraph({ heading, ...alignmentOf(block.align), children: runsOf(block.runs) })];
}

function paragraphOf(block: ParagraphBlock, place: Place): Written {
  const children = runsOf(block.runs, place.small);
  return [new Paragraph({ spacing: spaceAfter(place), ...alignmentOf(block.align), children })];
}

function pictureOf(block: Picture, place: Place): Written {
  const inches = Math.min(block.mm / MILLIMETRES_PER_INCH, place.width / TWIPS_PER_INCH);
  const width = inches * PIXELS_PER_INCH;
  const { data, type } = block.image;
  const height = (width * block.image.height) / block.image.width;
  if (height > HIGHEST_PICTURE) {
    throw new Error("a picture is higher than Word can show; give it a smaller width");
  }
  const transformation = { width, height };
  const picture = new ImageRun({ type, data, transformation });
  return [new Paragraph({ spacing: spaceAfter(place), ...alignmentOf(block.align), children: [picture] })];
}

function listOf(block: List, place: Place, draft: Draft): Written {
  const instance = draft.lists;
  draft.lists += 1;
  const reference = block.ordered ? LIST_OF_NUMBERS : LIST_OF_POINTS;
  const itemOf = (item: List["items"][number]): Paragraph =>
    new Paragraph({
      numbering: { reference, level: 0, instance },
      spacing: { after: SPACE_AFTER_ITEM },
      children: runsOf(item, place.small),
    });
  return block.items.map(itemOf);
}

/** Blocks side by side are a table without lines; the gap between two is the right margin of a cell. */
function rowOf(block: Row, place: Place, draft: Draft): Written {
  if (block.cells.length === 0) {
    return [];
  }
  const gap = twipsOf(GAP);
  const last = block.cells.length - 1;
  const free = place.width - gap * last;
  const innerOf = (index: number): number => Math.floor(free * (block.cells[index]?.share ?? 0));
  if (block.cells.some((_, index) => innerOf(index) <= 0)) {
    throw new Error(
      `${block.cells.length} blocks side by side leave no room for one of them in Word; give it a larger share or set fewer side by side`,
    );
  }
  const sizes = block.cells.map((_, index) => innerOf(index) + (index < last ? gap : 0));
  const cellOf = (cell: Row["cells"][number], index: number): TableCell => {
    const inner = cell.blocks.flatMap((child) =>
      partsOfBlock(child, { ...place, width: innerOf(index) }, draft),
    );
    return new TableCell({
      width: { size: sizes[index] ?? 0, type: WidthType.DXA },
      margins: { top: 0, bottom: 0, left: 0, right: index < last ? gap : 0 },
      children: inner.length > 0 ? inner : [gapOf(THIN_GAP)],
    });
  };
  const table = new Table({
    width: { size: sumOf(sizes), type: WidthType.DXA },
    columnWidths: sizes,
    layout: TableLayoutType.FIXED,
    borders: {
      top: NO_LINE,
      left: NO_LINE,
      right: NO_LINE,
      bottom: NO_LINE,
      insideVertical: NO_LINE,
      insideHorizontal: NO_LINE,
    },
    rows: [new TableRow({ children: block.cells.map(cellOf) })],
  });
  return [table, gapOf(THIN_GAP)];
}

export function partsOfBlock(block: Block, place: Place, draft: Draft): Written {
  switch (block.kind) {
    case BlockKind.heading:
      return headingOf(block);
    case BlockKind.paragraph:
      return paragraphOf(block, place);
    case BlockKind.image:
      return pictureOf(block, place);
    case BlockKind.row:
      return rowOf(block, place, draft);
    case BlockKind.list:
      return listOf(block, place, draft);
    case BlockKind.pagebreak:
      return [new Paragraph({ children: [new PageBreak()] })];
    case BlockKind.fields:
      return fieldsOf(block, place.width, draft.theme);
    case BlockKind.table:
      return tableOf(block, place.width, draft.theme);
  }
}

// The model of a document as a file of Word, with heading styles, lists, a head of a table that
// repeats on each page, and page fields.
import {
  type Block,
  type DocumentModel,
  type Page,
  PageSize,
  type Theme,
} from "@de-braighter/hexagon-documents";
import {
  AlignmentType,
  Document,
  Footer,
  Header,
  LevelFormat,
  Packer,
  PageOrientation,
  Paragraph,
} from "docx";
import {
  bandMarginOf,
  headingScaleOf,
  type Renderer,
  SMALL_COLOR,
  SMALL_SIZE,
  withHexColor,
} from "../measures.ts";
import { type Draft, LIST_OF_NUMBERS, LIST_OF_POINTS, partsOfBlock } from "./blocks.ts";
import type { Look } from "./text.ts";
import { twipsOf } from "./units.ts";

/** The name that a file carries as its creator. */
const CREATOR = "Declarative Hexagon";
/** Twips of the short and the long side of a sheet of paper. */
const PAPER = { [PageSize.A4]: [11906, 16838], [PageSize.LETTER]: [12240, 15840] } as const;
/** Word counts the size of a font in half points. */
const HALF_POINTS = 2;
/** Twips before and after a heading. */
const HEADING_SPACING = { before: 200, after: 120 };
/** Twips by which an item of a list stands in, and its mark out again. */
const LIST_INDENT = { left: 360, hanging: 260 };
const POINT_MARK = "•";
const NUMBER_MARK = "%1.";

const SMALL_LOOK: Look = { size: SMALL_SIZE * HALF_POINTS, color: SMALL_COLOR };

function headingStyleOf(theme: Theme, level: number) {
  const size = Math.round(theme.size * HALF_POINTS * headingScaleOf(level));
  return {
    run: { font: theme.font, bold: true, color: theme.color, size },
    paragraph: { spacing: HEADING_SPACING, keepNext: true },
  };
}

function stylesOf(theme: Theme) {
  return {
    default: {
      document: { run: { font: theme.font, size: theme.size * HALF_POINTS } },
      heading1: headingStyleOf(theme, 1),
      heading2: headingStyleOf(theme, 2),
      heading3: headingStyleOf(theme, 3),
    },
  };
}

type ListFormat = (typeof LevelFormat)[keyof typeof LevelFormat];

const listLevelsOf = (format: ListFormat, text: string) => [
  { level: 0, format, text, alignment: AlignmentType.LEFT, style: { paragraph: { indent: LIST_INDENT } } },
];

const NUMBERING = {
  config: [
    { reference: LIST_OF_POINTS, levels: listLevelsOf(LevelFormat.BULLET, POINT_MARK) },
    { reference: LIST_OF_NUMBERS, levels: listLevelsOf(LevelFormat.DECIMAL, NUMBER_MARK) },
  ],
};

function pageOf(page: Page) {
  const [width, height] = PAPER[page.size];
  const { top, right, bottom, left } = page.margin;
  return {
    size: {
      width,
      height,
      orientation: page.landscape ? PageOrientation.LANDSCAPE : PageOrientation.PORTRAIT,
    },
    margin: {
      top: twipsOf(top),
      right: twipsOf(right),
      bottom: twipsOf(bottom),
      left: twipsOf(left),
      header: twipsOf(bandMarginOf(top)),
      footer: twipsOf(bandMarginOf(bottom)),
    },
  };
}

/** The width between the margins, in twips. */
function innerWidthOf(page: Page): number {
  const [short, long] = PAPER[page.size];
  return (page.landscape ? long : short) - twipsOf(page.margin.left) - twipsOf(page.margin.right);
}

export const renderDocx: Renderer = async (given: DocumentModel) => {
  const document = withHexColor(given);
  const { theme, page } = document;
  const width = innerWidthOf(page);
  const draft: Draft = { theme, lists: 0 };
  // A band that writes nothing still needs a paragraph, or Word calls the file damaged.
  const bandOf = (blocks: readonly Block[]) => {
    const written = blocks.flatMap((block) => partsOfBlock(block, { width, small: SMALL_LOOK }, draft));
    return { children: written.length > 0 ? written : [new Paragraph({ children: [] })] };
  };
  const file = new Document({
    title: document.title,
    creator: CREATOR,
    styles: stylesOf(theme),
    numbering: NUMBERING,
    sections: [
      {
        properties: { titlePage: true, page: pageOf(page) },
        headers: {
          first: new Header(bandOf(document.header.first)),
          default: new Header(bandOf(document.header.rest)),
        },
        footers: {
          first: new Footer(bandOf(document.footer.first)),
          default: new Footer(bandOf(document.footer.rest)),
        },
        children: document.blocks.flatMap((block) => partsOfBlock(block, { width }, draft)),
      },
    ],
  });
  return new Uint8Array(await Packer.toArrayBuffer(file));
};

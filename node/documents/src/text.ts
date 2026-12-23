// A text of a definition, read as a small subset of Markdown: headings, lists, images and
// paragraphs.
import type { Context } from "./context.ts";
import type { Scope } from "./expression.ts";
import { type Block, BlockKind, type Image, type Run } from "./model.ts";
import { runsOf } from "./runs.ts";

const HEADING = /^(#{1,3}) (.+)$/;
const IMAGE = /^!\[([\d.]*)\]\(([^)]+)\)$/;
const LIST_ITEM = /^(-|\d+\.) (.+)$/;
const PAGE_BREAK = "---";
const BULLET = "-";
const MM_PER_INCH = 25.4;
const PIXELS_PER_INCH = 96;

/** The blocks so far, and the lines of the paragraph that is still open. */
type Draft = {
  readonly blocks: Block[];
  lines: string[];
  readonly runsOf: (text: string) => Run[];
  readonly imageOf: (path: string) => Image;
};

function closeParagraph(draft: Draft): void {
  if (draft.lines.length > 0) {
    draft.blocks.push({ kind: BlockKind.paragraph, runs: draft.runsOf(draft.lines.join("\n")) });
  }
  draft.lines = [];
}

function addHeading(draft: Draft, [, marks = "", title = ""]: RegExpExecArray): void {
  draft.blocks.push({ kind: BlockKind.heading, level: marks.length, runs: draft.runsOf(title) });
}

/** Without a width in mm, an image is as wide as its pixels are on a screen. */
function addImage(draft: Draft, [, width = "", path = ""]: RegExpExecArray): void {
  const image = draft.imageOf(path);
  const mm = width === "" ? (image.width * MM_PER_INCH) / PIXELS_PER_INCH : Number(width);
  if (!(mm > 0)) {
    throw new Error(`the width of the image ${path} must be a number of mm above 0`);
  }
  draft.blocks.push({ kind: BlockKind.image, image, mm });
}

/** An item joins the list before it, where that is of its kind. */
function addListItem(draft: Draft, [, bullet = "", words = ""]: RegExpExecArray): void {
  const ordered = bullet !== BULLET;
  const last = draft.blocks.at(-1);
  if (last?.kind === BlockKind.list && last.ordered === ordered) {
    last.items.push(draft.runsOf(words));
  } else {
    draft.blocks.push({ kind: BlockKind.list, ordered, items: [draft.runsOf(words)] });
  }
}

/** A line that is none of these belongs to the open paragraph, which the caller keeps. */
function addStructure(draft: Draft, line: string): boolean {
  const heading = HEADING.exec(line);
  const image = IMAGE.exec(line);
  const item = LIST_ITEM.exec(line);
  if (!heading && !image && !item && line !== PAGE_BREAK && line !== "") {
    return false;
  }
  closeParagraph(draft);
  if (heading) {
    addHeading(draft, heading);
  } else if (image) {
    addImage(draft, image);
  } else if (line === PAGE_BREAK) {
    draft.blocks.push({ kind: BlockKind.pagebreak });
  } else if (item) {
    addListItem(draft, item);
  }
  return true;
}

/** The structure is read before the data is filled in, so data never becomes markup. */
export function blocksOfText(source: string, scope: Scope, context: Context): Block[] {
  const draft: Draft = {
    blocks: [],
    lines: [],
    runsOf: (text) => runsOf(text, scope, context),
    imageOf: context.image,
  };
  for (const line of source.split("\n")) {
    const trimmed = line.trimEnd();
    if (!addStructure(draft, trimmed)) {
      draft.lines.push(trimmed);
    }
  }
  closeParagraph(draft);
  return draft.blocks;
}

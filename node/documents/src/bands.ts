// The header and the footer of a page.
import { blocksOf } from "./blocks.ts";
import { closedLengthOf } from "./cells.ts";
import { allowOnly, type Context } from "./context.ts";
import type { Scope } from "./expression.ts";
import { alignedBlocks, refusePageBreaks } from "./layout.ts";
import { Align, type Band, type Block, BlockKind } from "./model.ts";
import { type Entries, isRecord } from "./record.ts";
import { blocksOfText } from "./text.ts";

const BAR = "|";
const OPENING = "{";
const CLOSING = "}";
const WHERE = "header/footer";
const ALIGNS_OF_TWO = [Align.left, Align.right] as const;
const ALIGNS_OF_THREE = [Align.left, Align.center, Align.right] as const;
const SPLIT_KEYS = ["first", "rest"];

/** A band that names a first page of its own: `{first, rest}`. */
export const isSplitBand = (value: unknown): value is Entries =>
  isRecord(value) && ("first" in value || "rest" in value);

/**
 * The pieces of a line and the bars between them. The bar inside {value | format} is no separator.
 * A bracket that never closes ends a piece and is left out. Each sign is read once, so a line of
 * many such brackets costs no more than its length.
 */
function piecesOf(line: string): string[] {
  const closedLength = closedLengthOf(line);
  const pieces: string[] = [];
  let piece = "";
  let at = 0;
  while (at < line.length) {
    const sign = line.charAt(at);
    const closing = sign === OPENING && at < closedLength ? line.indexOf(CLOSING, at) : -1;
    const end = closing < 0 ? at + 1 : closing + 1;
    if (sign === BAR) {
      pieces.push(piece, BAR);
      piece = "";
    } else if (sign === OPENING && closing < 0) {
      pieces.push(piece);
      piece = "";
    } else {
      piece += line.slice(at, end);
    }
    at = end;
  }
  return [...pieces, piece].filter((each) => each !== "");
}

/** The parts of `left | center | right`. A text of several lines, and anything else, has none. */
export function partsOf(value: unknown): string[] {
  if (typeof value !== "string" || value.trim().includes("\n")) {
    return [];
  }
  const parts = [""];
  for (const piece of piecesOf(value)) {
    if (piece === BAR) {
      parts.push("");
    } else {
      parts[parts.length - 1] = piece.trim();
    }
  }
  return parts;
}

/** Two parts stand left and right, three left, in the centre and right. */
function rowOfParts(parts: readonly string[], scope: Scope, context: Context): Block {
  const aligns = parts.length === ALIGNS_OF_TWO.length ? ALIGNS_OF_TWO : ALIGNS_OF_THREE;
  const share = 1 / parts.length;
  const cells = aligns.map((align, index) => ({
    share,
    blocks: alignedBlocks(blocksOfText(parts[index] ?? "", scope, context), align),
  }));
  return { kind: BlockKind.row, cells };
}

/** What stands on one kind of page: nothing, `left | center | right`, or a list of blocks. */
function stripOf(value: unknown, scope: Scope, context: Context): Block[] {
  if (value === "") {
    return [];
  }
  const parts = partsOf(value);
  if (parts.length > ALIGNS_OF_THREE.length) {
    throw new Error("at most three parts: left | center | right");
  }
  if (parts.length > 1) {
    return [rowOfParts(parts, scope, context)];
  }
  return refusePageBreaks(blocksOf(value, scope, context, context.band ?? ""), WHERE);
}

export function bandOf(value: unknown, scope: Scope, context: Context): Band {
  if (isSplitBand(value)) {
    allowOnly(value, SPLIT_KEYS, WHERE);
    return {
      first: stripOf(value.first ?? "", scope, context),
      rest: stripOf(value.rest ?? "", scope, context),
    };
  }
  const both = stripOf(value, scope, context);
  return { first: both, rest: both };
}

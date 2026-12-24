// The header and the footer that Excel prints. It prints three texts per band, so blocks become
// left, centre and right. It takes no image there.
import {
  Align,
  type Block,
  BlockKind,
  PageMark,
  type Run,
  shownTextOf,
  type Theme,
} from "@de-braighter/hexagon-documents";
import { SMALL_SIZE } from "../measures.ts";

const LONGEST_BAND = 255;
/** The marks by which Excel names the left, the centre and the right text of a band. */
const SECTION_MARKS = { [Align.left]: "&L", [Align.center]: "&C", [Align.right]: "&R" } as const;
const SIDES = [Align.left, Align.center, Align.right] as const;
const CURRENT_PAGE = "&P";
const TOTAL_PAGES = "&N";

type TextsBySide = Record<Align, string[]>;

/** An ampersand starts a mark of Excel, so one of the text is doubled. */
const bandTextOf = (text: string): string => text.replaceAll("&", "&&");

function bandTextOfRun(run: Run): string {
  if (run.page) {
    return run.page === PageMark.current ? CURRENT_PAGE : TOTAL_PAGES;
  }
  return bandTextOf(run.text);
}

const bandTextOfRuns = (runs: readonly Run[]): string => runs.map(bandTextOfRun).join("");

/** The first block of a row prints left, its last right, and any between in the centre. */
function sideOfCell(index: number, count: number): Align {
  if (index === 0) {
    return Align.left;
  }
  return index === count - 1 ? Align.right : Align.center;
}

function collect(block: Block, side: Align, texts: TextsBySide, theme: Theme): void {
  switch (block.kind) {
    case BlockKind.heading:
    case BlockKind.paragraph:
      texts[block.align ?? side].push(bandTextOfRuns(block.runs));
      return;
    case BlockKind.list:
      texts[side].push(...block.items.map(bandTextOfRuns));
      return;
    case BlockKind.fields:
      texts[side].push(
        ...block.rows.map((row) => bandTextOf(`${row.label}: ${shownTextOf(row.cell, theme)}`)),
      );
      return;
    case BlockKind.row:
      block.cells.forEach((cell, index) => {
        const inner = sideOfCell(index, block.cells.length);
        for (const child of cell.blocks) {
          collect(child, inner, texts, theme);
        }
      });
      return;
    default:
      return;
  }
}

export function printedBandOf(blocks: readonly Block[], theme: Theme): string {
  const texts: TextsBySide = { left: [], center: [], right: [] };
  for (const block of blocks) {
    collect(block, Align.left, texts, theme);
  }
  const sectionOf = (side: Align): string =>
    texts[side].length > 0 ? `${SECTION_MARKS[side]}&${SMALL_SIZE} ${texts[side].join("\n")}` : "";
  const band = SIDES.map(sectionOf).join("");
  if (band.length > LONGEST_BAND) {
    throw new Error(
      `Excel allows at most ${LONGEST_BAND} characters per header or footer, this one has ${band.length}`,
    );
  }
  return band;
}

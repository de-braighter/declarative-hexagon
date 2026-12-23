// What holds for blocks wherever they stand: their alignment, and where a page may not break.
import { type Align, type Block, BlockKind } from "./model.ts";

/** A row, a header and a footer hold together, so the page break `---` has no place in them. */
export function refusePageBreaks(blocks: Block[], where: string): Block[] {
  if (blocks.some((block) => block.kind === BlockKind.pagebreak)) {
    throw new Error(`the page break --- is not allowed in: ${where}`);
  }
  return blocks;
}

/** A block keeps an alignment of its own; a row hands the alignment on to its cells. */
function alignedBlock(block: Block, align: Align): Block {
  switch (block.kind) {
    case BlockKind.row:
      return {
        ...block,
        cells: block.cells.map((cell) => ({ ...cell, blocks: alignedBlocks(cell.blocks, align) })),
      };
    case BlockKind.heading:
    case BlockKind.paragraph:
    case BlockKind.image:
      return { ...block, align: block.align ?? align };
    case BlockKind.pagebreak:
      return block;
    default:
      throw new Error("align applies to text and images only");
  }
}

export const alignedBlocks = (blocks: readonly Block[], align: Align): Block[] =>
  blocks.map((block) => alignedBlock(block, align));

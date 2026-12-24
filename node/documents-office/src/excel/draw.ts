// The blocks of a document on a sheet, one below the other.
import {
  type Block,
  BlockKind,
  type Heading,
  type List,
  type Paragraph,
  type Row,
  type Run,
} from "@de-braighter/hexagon-documents";
import { headingScaleOf } from "../measures.ts";
import { putText } from "./cells.ts";
import { type Span, spansOf } from "./columns.ts";
import { drawPicture } from "./draw-picture.ts";
import { drawFields, drawTable } from "./draw-table.ts";
import { type Drawing, opaqueColorOf } from "./sheet.ts";

const POINT_MARK = "• ";

function drawHeading(drawing: Drawing, heading: Heading, span: Span): void {
  const { color, size } = drawing.theme;
  const font = {
    bold: true,
    color: opaqueColorOf(color),
    size: Math.round(size * headingScaleOf(heading.level)),
  };
  putText(drawing, heading.runs, span, heading.align ? { font, align: heading.align } : { font });
}

/** The runs of each line of a paragraph. */
function linesOf(runs: readonly Run[]): Run[][] {
  const lines: Run[][] = [[]];
  for (const run of runs) {
    run.text.split("\n").forEach((text, index) => {
      if (index > 0) {
        lines.push([]);
      }
      lines.at(-1)?.push({ ...run, text });
    });
  }
  return lines;
}

/** One row of Excel per line, so that a long address does not stretch the row of its neighbour. */
function drawParagraph(drawing: Drawing, paragraph: Paragraph, span: Span): void {
  for (const line of linesOf(paragraph.runs)) {
    putText(drawing, line, span, paragraph.align ? { align: paragraph.align } : {});
  }
  drawing.row += 1;
}

function drawList(drawing: Drawing, list: List, span: Span): void {
  list.items.forEach((item, index) => {
    putText(drawing, [{ text: list.ordered ? `${index + 1}. ` : POINT_MARK }, ...item], span);
  });
  drawing.row += 1;
}

/** Blocks side by side start in one row; the next block starts below the tallest of them. */
function drawRow(drawing: Drawing, row: Row, span: Span): void {
  const start = drawing.row;
  let end = start;
  drawing.depth += 1;
  spansOf(row, span).forEach((inner, index) => {
    drawing.row = start;
    for (const child of row.cells[index]?.blocks ?? []) {
      drawBlock(drawing, child, inner);
    }
    end = Math.max(end, drawing.row);
  });
  drawing.depth -= 1;
  drawing.row = end;
}

/** A page ends after a row once only: Excel takes no second break at one row. */
function breakPage(drawing: Drawing): void {
  const last = drawing.row - 1;
  if (last >= 1 && !drawing.breaks.has(last)) {
    drawing.breaks.add(last);
    drawing.sheet.getRow(last).addPageBreak();
  }
}

export function drawBlock(drawing: Drawing, block: Block, span: Span): void {
  switch (block.kind) {
    case BlockKind.heading:
      drawHeading(drawing, block, span);
      return;
    case BlockKind.paragraph:
      drawParagraph(drawing, block, span);
      return;
    case BlockKind.image:
      drawPicture(drawing, block, span);
      return;
    case BlockKind.row:
      drawRow(drawing, block, span);
      return;
    case BlockKind.list:
      drawList(drawing, block, span);
      return;
    case BlockKind.pagebreak:
      breakPage(drawing);
      return;
    case BlockKind.fields:
      drawFields(drawing, block, span);
      return;
    case BlockKind.table:
      drawTable(drawing, block, span);
      return;
  }
}

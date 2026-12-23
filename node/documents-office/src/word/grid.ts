// A table without outer lines, which Word draws fields, tables and blocks side by side with.
import {
  AlignmentType,
  BorderStyle,
  LineRuleType,
  Paragraph,
  ShadingType,
  Table,
  TableCell,
  TableLayoutType,
  type TableRow,
  WidthType,
} from "docx";
import { RULE_COLOR, sumOf } from "../measures.ts";
import { type Look, textRunsOf } from "./text.ts";

export const NO_LINE = { style: BorderStyle.NONE, size: 0, color: "auto" };
/** Twips above and below, and left and right, of the text of a cell. */
const CELL_MARGINS = { top: 60, bottom: 60, left: 80, right: 80 };
/** Eighths of a point. */
const TOTAL_LINE_SIZE = 8;
const RULE_SIZE = 4;
/** Twips of the paragraph that Word asks for after a table of rows. */
export const GAP_AFTER_GRID = 240;

/** What a cell shows beside its text. `line` is the colour of a line above it. */
export type CellLook = { right?: boolean; run?: Look; fill?: string; line?: string };

/** Word asks for a paragraph after every table; its exact height is the gap. */
export const gapOf = (twips: number): Paragraph =>
  new Paragraph({
    spacing: { before: 0, after: 0, line: twips, lineRule: LineRuleType.EXACT },
    children: [],
  });

export function cellOfText(text: string, size: number, look: CellLook = {}): TableCell {
  const top = look.line ? { style: BorderStyle.SINGLE, size: TOTAL_LINE_SIZE, color: look.line } : NO_LINE;
  const alignment = look.right ? AlignmentType.RIGHT : AlignmentType.LEFT;
  return new TableCell({
    width: { size, type: WidthType.DXA },
    margins: CELL_MARGINS,
    ...(look.fill && { shading: { type: ShadingType.CLEAR, fill: look.fill, color: "auto" } }),
    borders: { left: NO_LINE, right: NO_LINE, top },
    children: [new Paragraph({ alignment, children: textRunsOf(text, look.run) })],
  });
}

/** `hasRules` draws a line between two rows. */
export function gridOf(sizes: number[], rows: TableRow[], hasRules: boolean): (Table | Paragraph)[] {
  const rule = hasRules ? { style: BorderStyle.SINGLE, size: RULE_SIZE, color: RULE_COLOR } : NO_LINE;
  const grid = new Table({
    width: { size: sumOf(sizes), type: WidthType.DXA },
    columnWidths: sizes,
    layout: TableLayoutType.FIXED,
    rows,
    borders: {
      top: NO_LINE,
      left: NO_LINE,
      right: NO_LINE,
      insideVertical: NO_LINE,
      bottom: NO_LINE,
      insideHorizontal: rule,
    },
  });
  return [grid, gapOf(GAP_AFTER_GRID)];
}

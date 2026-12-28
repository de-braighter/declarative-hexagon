// The model of a document as a file of Excel: numbers and days as values, formulas that Excel
// computes, and one sheet per heading of level 1.
import { type Block, BlockKind, type DocumentModel } from "@de-braighter/hexagon-documents";
import { type Renderer, withHexColor } from "../measures.ts";
import { columnWidthsOf } from "./columns.ts";
import { drawBlock } from "./draw.ts";
import { emptySheet, type Sheet } from "./file/content.ts";
import { fileOf } from "./file/workbook-file.ts";
import { printXmlOf } from "./print.ts";
import type { Drawing } from "./sheet.ts";
import { sheetNamesOf, sheetsOf } from "./sheet-names.ts";

function sheetOf(blocks: readonly Block[], { theme }: DocumentModel): Sheet {
  const widths = columnWidthsOf(blocks, theme);
  const sheet = emptySheet(widths);
  const tables = blocks.filter((block) => block.kind === BlockKind.table).length;
  const drawing: Drawing = { sheet, theme, widths, tables, depth: 0, row: 1 };
  for (const block of blocks) {
    drawBlock(drawing, block, { from: 1, to: widths.length });
  }
  return sheet;
}

export const renderXlsx: Renderer = async (given: DocumentModel) => {
  const document = withHexColor(given);
  const print = printXmlOf(document);
  const blocksOfSheets = sheetsOf(document.blocks);
  const names = sheetNamesOf(blocksOfSheets, document);
  const sheets = blocksOfSheets.map((blocks, index) => ({
    name: names[index] ?? "",
    sheet: sheetOf(blocks, document),
  }));
  return fileOf(sheets, document.title, print);
};

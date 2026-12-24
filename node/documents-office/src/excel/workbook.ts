// The model of a document as a file of Excel: numbers and days as values, formulas that Excel
// computes, and one sheet per heading of level 1.
import { type Block, BlockKind, type DocumentModel, PageSize } from "@de-braighter/hexagon-documents";
import ExcelJS from "exceljs";
import { bandMarginOf, MILLIMETRES_PER_INCH, type Renderer, withHexColor } from "../measures.ts";
import { columnWidthsOf } from "./columns.ts";
import { drawBlock } from "./draw.ts";
import { printedBandOf } from "./print-bands.ts";
import type { Drawing } from "./sheet.ts";
import { sheetNamesOf, sheetsOf } from "./sheet-names.ts";

/** The number by which Excel names the paper A4. */
const PAPER_A4 = 9;

const inchesOf = (millimetres: number): number => millimetres / MILLIMETRES_PER_INCH;

function headerFooterOf(document: DocumentModel) {
  const { header, footer, theme } = document;
  return {
    differentFirst: true,
    firstHeader: printedBandOf(header.first, theme),
    firstFooter: printedBandOf(footer.first, theme),
    oddHeader: printedBandOf(header.rest, theme),
    oddFooter: printedBandOf(footer.rest, theme),
  };
}

/** A sheet prints as wide as one page and as long as it needs. */
function pageSetupOf({ page }: DocumentModel): Partial<ExcelJS.PageSetup> {
  const { top, right, bottom, left } = page.margin;
  return {
    ...(page.size === PageSize.A4 && { paperSize: PAPER_A4 }),
    orientation: page.landscape ? "landscape" : "portrait",
    fitToPage: true,
    fitToWidth: 1,
    fitToHeight: 0,
    margins: {
      top: inchesOf(top),
      bottom: inchesOf(bottom),
      left: inchesOf(left),
      right: inchesOf(right),
      header: inchesOf(bandMarginOf(top)),
      footer: inchesOf(bandMarginOf(bottom)),
    },
  };
}

function drawSheet(
  book: ExcelJS.Workbook,
  name: string,
  blocks: readonly Block[],
  document: DocumentModel,
): void {
  const sheet = book.addWorksheet(name, {
    views: [{ showGridLines: false }],
    headerFooter: headerFooterOf(document),
    pageSetup: pageSetupOf(document),
  });
  const widths = columnWidthsOf(blocks, document.theme);
  widths.forEach((width, index) => {
    sheet.getColumn(index + 1).width = width;
  });
  const tables = blocks.filter((block) => block.kind === BlockKind.table).length;
  const drawing: Drawing = {
    book,
    sheet,
    theme: document.theme,
    widths,
    tables,
    depth: 0,
    breaks: new Set(),
    row: 1,
  };
  for (const block of blocks) {
    drawBlock(drawing, block, { from: 1, to: widths.length });
  }
}

export const renderXlsx: Renderer = async (given: DocumentModel) => {
  const document = withHexColor(given);
  const book = new ExcelJS.Workbook();
  book.title = document.title;
  // Excel computes every formula when it opens the file, so no stored result can be stale.
  book.calcProperties.fullCalcOnLoad = true;
  const sheets = sheetsOf(document.blocks);
  const names = sheetNamesOf(sheets, document);
  sheets.forEach((blocks, index) => {
    drawSheet(book, names[index] ?? "", blocks, document);
  });
  return new Uint8Array(await book.xlsx.writeBuffer());
};

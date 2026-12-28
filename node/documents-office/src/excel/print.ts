// What every sheet of a document prints: the page, and the header and the footer.
import { type Block, type DocumentModel, PageSize } from "@de-braighter/hexagon-documents";
import { bandMarginOf, MILLIMETRES_PER_INCH } from "../measures.ts";
import type { PrintXml } from "./file/workbook-file.ts";
import { markupOf } from "./file/xml.ts";
import { printedBandOf } from "./print-bands.ts";

/** The number by which Excel names the paper A4. Letter is the paper it takes where none is named. */
const PAPER_A4 = 9;
/** Excel writes this where the printer decides how fine it prints. */
const DOTS_OF_THE_PRINTER = 4294967295;

const inchesOf = (millimetres: number): number => millimetres / MILLIMETRES_PER_INCH;

/** A sheet prints as wide as one page and as long as it needs. */
function pageXmlOf({ page }: DocumentModel): string {
  const { top, right, bottom, left } = page.margin;
  const paper = page.size === PageSize.A4 ? ` paperSize="${PAPER_A4}"` : "";
  return (
    `<pageMargins left="${inchesOf(left)}" right="${inchesOf(right)}" top="${inchesOf(top)}" ` +
    `bottom="${inchesOf(bottom)}" header="${inchesOf(bandMarginOf(top))}" footer="${inchesOf(bandMarginOf(bottom))}"/>` +
    `<pageSetup${paper} orientation="${page.landscape ? "landscape" : "portrait"}" ` +
    `horizontalDpi="${DOTS_OF_THE_PRINTER}" verticalDpi="${DOTS_OF_THE_PRINTER}" ` +
    'scale="100" fitToWidth="1" fitToHeight="0"/>'
  );
}

function bandsXmlOf({ header, footer, theme }: DocumentModel): string {
  const bandXmlOf = (tag: string, blocks: readonly Block[]): string => {
    const text = printedBandOf(blocks, theme);
    return text === "" ? "" : `<${tag}>${markupOf(text)}</${tag}>`;
  };
  // Of two bands that are too long, the one of the first page is refused, though the file names it last.
  const ofFirst = bandXmlOf("firstHeader", header.first) + bandXmlOf("firstFooter", footer.first);
  const xml = bandXmlOf("oddHeader", header.rest) + bandXmlOf("oddFooter", footer.rest) + ofFirst;
  return `<headerFooter differentFirst="1"${xml === "" ? "/>" : `>${xml}</headerFooter>`}`;
}

export const printXmlOf = (document: DocumentModel): PrintXml => ({
  page: pageXmlOf(document),
  bands: bandsXmlOf(document),
});

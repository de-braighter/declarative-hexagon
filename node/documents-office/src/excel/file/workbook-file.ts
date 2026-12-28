// Sheets as the bytes of a file of Excel.
import {
  type Archive,
  addDrawingPart,
  addImage,
  addLink,
  addSheetPart,
  bytesOf,
  emptyArchive,
  type Links,
} from "./archive.ts";
import type { Sheet } from "./content.ts";
import { drawingXmlOf } from "./drawing-xml.ts";
import { breaksXmlOf, cellsXmlOf, columnsXmlOf, dimensionOf } from "./sheet-xml.ts";
import { firstStyles, type Styles, stylesXmlOf, textsXmlOf } from "./styles.ts";
import { MAIN, markupOf, RELATIONSHIPS } from "./xml.ts";

/** What each sheet of a file prints: its paper and margins, and its header and footer, as XML. */
export type PrintXml = { page: string; bands: string };

export type NamedSheet = { name: string; sheet: Sheet };

const NAMESPACES = `xmlns="${MAIN}" xmlns:r="${RELATIONSHIPS}"`;
/** The height of a row in the newer form of the format, which an older program leaves out. */
const NEWER_NAMESPACES =
  'xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" mc:Ignorable="x14ac" ' +
  'xmlns:x14ac="http://schemas.microsoft.com/office/spreadsheetml/2009/9/ac"';

/** The reference of a sheet to its pictures, or nothing where it has none. */
function addPictures(archive: Archive, sheet: Sheet, number: number, sheetLinks: Links): string {
  if (sheet.pictures.length === 0) {
    return "";
  }
  const links: Links = [];
  const ids = sheet.pictures.map(({ image }) => addLink(links, "image", `../${addImage(archive, image)}`));
  const name = `drawings/drawing${number}.xml`;
  addDrawingPart(archive, name, drawingXmlOf(sheet, ids), links);
  return `<drawing r:id="${addLink(sheetLinks, "drawing", `../${name}`)}"/>`;
}

function addSheet(
  archive: Archive,
  sheet: Sheet,
  number: number,
  { styles, print }: { styles: Styles; print: PrintXml },
): string {
  const links: Links = [];
  const xml =
    `<worksheet ${NAMESPACES} ${NEWER_NAMESPACES}><sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>` +
    `<dimension ref="${dimensionOf(sheet)}"/>` +
    '<sheetViews><sheetView workbookViewId="0" showGridLines="0"/></sheetViews>' +
    '<sheetFormatPr defaultRowHeight="15" outlineLevelRow="0" outlineLevelCol="0" x14ac:dyDescent="55"/>' +
    columnsXmlOf(sheet) +
    cellsXmlOf(sheet, styles) +
    print.page +
    print.bands +
    breaksXmlOf(sheet) +
    addPictures(archive, sheet, number, links);
  const name = `worksheets/sheet${number}.xml`;
  addSheetPart(archive, name, "worksheet", `${xml}</worksheet>`, links);
  return name;
}

/** The names by which Excel knows the row of a sheet that each page repeats. */
function definedNamesXmlOf(sheets: readonly NamedSheet[]): string {
  const xml = sheets.map(({ name, sheet: { repeatedRow } }, index) =>
    repeatedRow === undefined
      ? ""
      : `<definedName name="_xlnm.Print_Titles" localSheetId="${index}">` +
        `&apos;${markupOf(name)}&apos;!$${repeatedRow}:$${repeatedRow}</definedName>`,
  );
  return xml.some(Boolean) ? `<definedNames>${xml.join("")}</definedNames>` : "";
}

export function fileOf(sheets: readonly NamedSheet[], title: string, print: PrintXml): Promise<Uint8Array> {
  const archive = emptyArchive();
  const styles = firstStyles();
  const links: Links = [];
  const entries = sheets.map(({ name, sheet }, index) => {
    const number = index + 1;
    const link = addLink(links, "worksheet", addSheet(archive, sheet, number, { styles, print }));
    return `<sheet name="${markupOf(name)}" sheetId="${number}" r:id="${link}"/>`;
  });
  addLink(links, "styles", "styles.xml");
  addSheetPart(archive, "styles.xml", "styles", stylesXmlOf(styles));
  if (styles.usedTexts > 0) {
    addLink(links, "sharedStrings", "sharedStrings.xml");
    addSheetPart(archive, "sharedStrings.xml", "sharedStrings", textsXmlOf(styles));
  }
  // Excel computes every formula when it opens the file, so no stored result can be stale.
  const workbook =
    `<workbook ${NAMESPACES}><sheets>${entries.join("")}</sheets>${definedNamesXmlOf(sheets)}` +
    '<calcPr calcId="171027" fullCalcOnLoad="1"/></workbook>';
  addSheetPart(archive, "workbook.xml", "sheet.main", workbook, links);
  return bytesOf(archive, "workbook.xml", title);
}

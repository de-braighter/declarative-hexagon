// The pictures of a sheet, which lie in a part of their own.
import type { PlacedPicture, Sheet } from "./content.ts";
import { RELATIONSHIPS } from "./xml.ts";

const DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing";
const DRAWING_MAIN = "http://schemas.openxmlformats.org/drawingml/2006/main";
/** The unit in which Excel measures a picture. */
const UNITS_PER_PIXEL = 9525;
/** The part of a column that lies left of a picture is counted in ten thousandths of a character. */
const PARTS_PER_CHARACTER = 10_000;

const unitsOf = (pixels: number): number => Math.floor(pixels * UNITS_PER_PIXEL);

function anchorXmlOf(sheet: Sheet, picture: PlacedPicture, number: number, link: string): string {
  const { edge, row, width, height } = picture;
  const column = Math.floor(edge);
  const inset = Math.floor((edge - column) * Math.floor((sheet.widths[column] ?? 0) * PARTS_PER_CHARACTER));
  return (
    `<xdr:oneCellAnchor editAs="oneCell"><xdr:from><xdr:col>${column}</xdr:col><xdr:colOff>${inset}</xdr:colOff>` +
    `<xdr:row>${row - 1}</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from>` +
    `<xdr:ext cx="${unitsOf(width)}" cy="${unitsOf(height)}"/><xdr:pic><xdr:nvPicPr>` +
    `<xdr:cNvPr id="${number}" name="Picture ${number}"></xdr:cNvPr>` +
    '<xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr>' +
    `<xdr:blipFill><a:blip xmlns:r="${RELATIONSHIPS}" r:embed="${link}" cstate="print"/>` +
    "<a:stretch><a:fillRect/></a:stretch></xdr:blipFill>" +
    '<xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/></a:xfrm>' +
    '<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:oneCellAnchor>'
  );
}

/** `links` holds for each picture the id by which the part names its bytes. */
export function drawingXmlOf(sheet: Sheet, links: readonly string[]): string {
  const anchors = sheet.pictures.map((picture, index) =>
    anchorXmlOf(sheet, picture, index + 1, links[index] ?? ""),
  );
  return `<xdr:wsDr xmlns:xdr="${DRAWING}" xmlns:a="${DRAWING_MAIN}">${anchors.join("")}</xdr:wsDr>`;
}

// The archive that a file of Excel is: parts of XML and pictures, with the types and the relationships by which Excel
// finds each part. The same parts give the same bytes, whenever they are written.
import type { Picture } from "@de-braighter/hexagon-documents";
import { ImageType } from "@de-braighter/hexagon-documents";
import JSZip from "jszip";
import { DECLARATION, markupOf, RELATIONSHIPS } from "./xml.ts";

type Image = Picture["image"];

const PACKAGE = "http://schemas.openxmlformats.org/package/2006";
const CORE_PROPERTIES = `${PACKAGE}/relationships/metadata/core-properties`;
const DOCUMENT_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
const DRAWING_TYPE = "application/vnd.openxmlformats-officedocument.drawing";
const FOLDER = "xl";
/** The earliest time that an archive can hold. */
const NO_TIME = new Date(Date.UTC(1980, 0, 1));
const EXTENSIONS = { [ImageType.png]: "png", [ImageType.jpg]: "jpg" } as const;

/** The relationships of one part, each as its type and the part that it names. */
export type Links = { type: string; target: string }[];

type PlacedImage = { image: Image; name: string };

export type Archive = { parts: Map<string, string>; types: string[]; images: PlacedImage[] };

export const emptyArchive = (): Archive => ({ parts: new Map(), types: [], images: [] });

function addLinkOfType(links: Links, type: string, target: string): string {
  links.push({ type, target });
  return `rId${links.length}`;
}

/** The id of a new relationship; `kind` is the last word of its type, such as `image`. */
export const addLink = (links: Links, kind: string, target: string): string =>
  addLinkOfType(links, `${RELATIONSHIPS}/${kind}`, target);

function linksXmlOf(links: Links): string {
  const linkXmlOf = ({ type, target }: Links[number], index: number): string =>
    `<Relationship Id="rId${index + 1}" Type="${type}" Target="${target}"/>`;
  return `${DECLARATION}<Relationships xmlns="${PACKAGE}/relationships">${links.map(linkXmlOf).join("")}</Relationships>`;
}

function addPart(archive: Archive, name: string, contentType: string, xml: string, links: Links): void {
  archive.parts.set(`${FOLDER}/${name}`, DECLARATION + xml);
  archive.types.push(`<Override PartName="/${FOLDER}/${name}" ContentType="${contentType}+xml"/>`);
  if (links.length > 0) {
    const nameStart = name.lastIndexOf("/") + 1;
    const beside = `${name.slice(0, nameStart)}_rels/${name.slice(nameStart)}.rels`;
    archive.parts.set(`${FOLDER}/${beside}`, linksXmlOf(links));
  }
}

/** `type` is the end of the content type, such as `styles`. */
export const addSheetPart = (
  archive: Archive,
  name: string,
  type: string,
  xml: string,
  links: Links = [],
): void => addPart(archive, name, DOCUMENT_TYPE + type, xml, links);

export const addDrawingPart = (archive: Archive, name: string, xml: string, links: Links): void =>
  addPart(archive, name, DRAWING_TYPE, xml, links);

const isSameImage = (one: Image, other: Image): boolean =>
  one.type === other.type &&
  one.data.length === other.data.length &&
  one.data.every((byte, index) => byte === other.data[index]);

/** The name of a picture below the folder. The same picture lies in the file once. */
export function addImage(archive: Archive, image: Image): string {
  const known = archive.images.find((placed) => isSameImage(placed.image, image));
  if (known !== undefined) {
    return known.name;
  }
  const name = `media/image${archive.images.length + 1}.${EXTENSIONS[image.type]}`;
  archive.images.push({ image, name });
  return name;
}

const typesXmlOf = (types: readonly string[]): string =>
  `${DECLARATION}<Types xmlns="${PACKAGE}/content-types">` +
  '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>' +
  '<Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/>' +
  `<Default Extension="jpg" ContentType="image/jpeg"/>${types.join("")}<Override PartName="/docProps/core.xml" ` +
  'ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>';

const propertiesXmlOf = (title: string): string =>
  `${DECLARATION}<cp:coreProperties xmlns:cp="${PACKAGE}/metadata/core-properties" ` +
  `xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>${markupOf(title)}</dc:title>` +
  "<dc:creator>Declarative Hexagon</dc:creator></cp:coreProperties>";

/** `main` is the part that Excel opens first. */
export function bytesOf(archive: Archive, main: string, title: string): Promise<Uint8Array> {
  const links: Links = [];
  addLink(links, "officeDocument", `${FOLDER}/${main}`);
  addLinkOfType(links, CORE_PROPERTIES, "docProps/core.xml");
  const zip = new JSZip();
  const add = (name: string, content: string | Uint8Array): void => {
    zip.file(name, content, { date: NO_TIME, createFolders: false });
  };
  add("[Content_Types].xml", typesXmlOf(archive.types));
  add("_rels/.rels", linksXmlOf(links));
  add("docProps/core.xml", propertiesXmlOf(title));
  for (const [name, xml] of archive.parts) {
    add(name, xml);
  }
  for (const { image, name } of archive.images) {
    add(`${FOLDER}/${name}`, image.data);
  }
  return zip.generateAsync({ type: "uint8array", compression: "DEFLATE" });
}

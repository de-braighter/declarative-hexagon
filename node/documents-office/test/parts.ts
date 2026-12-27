// What a file of Word or Excel shows, part by part, without the ids by which its parts find one another. Another
// implementation numbers them in its own way, so the shared cases compare these parts and not the bytes of the file.
import { createHash } from "node:crypto";
import JSZip from "jszip";

/** The parts of a file by their name, such as `body`. */
export type Parts = Record<string, string>;

type Files = ReadonlyMap<string, Uint8Array>;

const PICTURE_DIGITS = 12;

async function filesOf(archive: Uint8Array): Promise<Files> {
  const { files } = await JSZip.loadAsync(archive);
  const read = Object.values(files).filter((file) => !file.dir);
  const contents = await Promise.all(read.map((file) => file.async("uint8array")));
  return new Map(read.map((file, index) => [file.name, contents[index] ?? new Uint8Array()]));
}

export const digestOf = (content: string | Uint8Array): string =>
  createHash("sha256").update(content).digest("hex");

const textOf = (files: Files, name: string): string => new TextDecoder().decode(files.get(name));

/** The path that a part names as the target of a relationship, by its id. */
function targetOf(files: Files, name: string, id: string): string {
  const slash = name.lastIndexOf("/") + 1;
  const links = textOf(files, `${name.slice(0, slash)}_rels/${name.slice(slash)}.rels`);
  const link = links.match(new RegExp(`<Relationship [^>]*Id="${id}"[^>]*>`))?.[0] ?? "";
  const target = link.match(/Target="([^"]*)"/)?.[1] ?? "";
  return new URL(target, `file:///${name}`).pathname.slice(1);
}

/** A picture is named by its bytes. */
const withPictures = (files: Files, name: string, xml: string): string =>
  xml.replace(/r:embed="([^"]*)"/g, (_, id: string) => {
    const picture = files.get(targetOf(files, name, id)) ?? "";
    return `picture="${digestOf(picture).slice(0, PICTURE_DIGITS)}"`;
  });

const between = (xml: string, start: string, end: string): string =>
  xml.includes(start) ? xml.slice(xml.indexOf(start), xml.lastIndexOf(end) + end.length) : "";

const contentOf = (xml: string, tag: string): string =>
  between(xml, `<${tag}`, `</${tag}>`)
    .replace(/^<[^>]*>/, "")
    .replace(/<[^>]*>$/, "");

const COMPARED_STYLES = ["Heading1", "Heading2", "Heading3", "ListParagraph"];

function stylesOf(xml: string): string {
  const styleOf = (id: string): string =>
    xml.match(new RegExp(`<w:style [^>]*w:styleId="${id}".*?</w:style>`))?.[0] ?? "";
  return between(xml, "<w:docDefaults>", "</w:docDefaults>") + COMPARED_STYLES.map(styleOf).join("");
}

/** The number of a list says of which kind it is, and which list of the file. */
function withLists(files: Files, xml: string, met: string[]): string {
  const numbering = textOf(files, "word/numbering.xml");
  return xml.replace(/<w:numId w:val="(\d+)"\/>/g, (_, number: string) => {
    if (!met.includes(number)) {
      met.push(number);
    }
    const kind = numbering.match(
      new RegExp(`<w:num w:numId="${number}"><w:abstractNumId w:val="(\\d+)"/>(.*?)</w:num>`),
    );
    const level = numbering.match(new RegExp(`w:abstractNumId="${kind?.[1]}".*?(<w:numFmt.*?)</w:lvl>`))?.[1];
    return `<list number="${met.indexOf(number) + 1}">${kind?.[2]}${level}</list>`;
  });
}

export async function wordPartsOf(archive: Uint8Array): Promise<Parts> {
  const files = await filesOf(archive);
  const main = "word/document.xml";
  const document = textOf(files, main);
  const met: string[] = [];
  const partOf = (name: string, tag: string): string =>
    withLists(files, withPictures(files, name, contentOf(textOf(files, name), tag)), met).replace(
      /<wp:docPr id="\d+"/g,
      "<wp:docPr",
    );
  const bandOf = (kind: string, page: string): string => {
    const id = document.match(new RegExp(`<w:${kind}Reference w:type="${page}" r:id="([^"]*)"/>`))?.[1] ?? "";
    return partOf(targetOf(files, main, id), kind === "header" ? "w:hdr" : "w:ftr");
  };
  return {
    body: partOf(main, "w:body").replace(/<w:(header|footer)Reference [^>]*>/g, ""),
    firstHeader: bandOf("header", "first"),
    otherHeader: bandOf("header", "default"),
    firstFooter: bandOf("footer", "first"),
    otherFooter: bandOf("footer", "default"),
    styles: stylesOf(textOf(files, "word/styles.xml")),
  };
}

const namesOf = (workbook: string): string[] =>
  [...workbook.matchAll(/<sheet [^>]*name="([^"]*)"/g)].map(([, name]) => name ?? "");

/** The sheets of a file of Excel in their order, each with its drawing in place of the reference to it. */
function sheetsOf(files: Files, workbook: string): string[] {
  const ids = [...workbook.matchAll(/<sheet [^>]*r:id="([^"]*)"/g)].map(([, id]) => id ?? "");
  return ids.map((id) => {
    const name = targetOf(files, "xl/workbook.xml", id);
    return contentOf(textOf(files, name), "worksheet").replace(
      /<drawing r:id="([^"]*)"\/>/,
      (_, drawing: string) => {
        const file = targetOf(files, name, drawing);
        return withPictures(files, file, contentOf(textOf(files, file), "xdr:wsDr")).replace(
          /<a:extLst>.*?<\/a:extLst>/g,
          "",
        );
      },
    );
  });
}

export async function excelPartsOf(archive: Uint8Array): Promise<Parts> {
  const files = await filesOf(archive);
  const workbook = textOf(files, "xl/workbook.xml");
  const styles = textOf(files, "xl/styles.xml");
  return {
    names: namesOf(workbook).join("\n"),
    definedNames: contentOf(workbook, "definedNames"),
    texts: contentOf(textOf(files, "xl/sharedStrings.xml"), "sst"),
    formats: contentOf(styles, "numFmts"),
    fonts: contentOf(styles, "fonts"),
    fills: contentOf(styles, "fills"),
    borders: contentOf(styles, "borders"),
    looks: contentOf(styles, "cellXfs"),
    ...Object.fromEntries(sheetsOf(files, workbook).map((sheet, index) => [`sheet${index + 1}`, sheet])),
  };
}

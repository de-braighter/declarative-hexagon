// The looks of the cells of a file, each stored once, and the texts of the cells, each stored once too.
import type { Align } from "@de-braighter/hexagon-documents";
import { MAIN, markupOf, textXmlOf } from "./xml.ts";

/** A colour is six hexadecimal digits. */
export type Font = { name: string; size: number; bold?: boolean; italic?: boolean; color?: string };

export type CellLook = {
  format?: string;
  font?: Font;
  fill?: string;
  /** The colour of a line above the cell. */
  lineAbove?: string;
  /** The colour of a line below the cell. */
  lineBelow?: string;
  alignment?: { horizontal: Align; isAtTop: boolean; wraps: boolean };
};

export type TextRun = { text: string; font: Font };

/** Things of one kind, each stored once under a number that counts from 0. */
type Numbered = Map<string, number>;

export type Styles = Record<"formats" | "fonts" | "fills" | "borders" | "looks" | "texts", Numbered> & {
  usedTexts: number;
};

const FIRST_OWN_FORMAT = 164;
/** The formats that Excel knows by a number. */
const KNOWN_FORMATS: ReadonlyMap<string, number> = new Map([
  ["#,##0", 3],
  ["#,##0.00", 4],
  ["mm-dd-yy", 14],
  ["@", 49],
]);
/** What Excel expects as the first font, fills and look of every file. */
const FIRST_FONT =
  '<font><color theme="1"/><family val="2"/><scheme val="minor"/><sz val="11"/><name val="Calibri"/></font>';
const FIRST_FILLS = ["none", "gray125"].map((type) => `<fill><patternFill patternType="${type}"/></fill>`);
const FIRST_LOOK = '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>';

/** Excel names a colour with its opacity in front. */
const opaqueColorOf = (color: string): string => `rgb="FF${color}"`;

const borderXmlOf = (top: string, bottom: string): string =>
  `<border><left/><right/>${top || "<top/>"}${bottom || "<bottom/>"}<diagonal/></border>`;

const numberedOf = (...first: string[]): Numbered => new Map(first.map((xml, index) => [xml, index]));

export const firstStyles = (): Styles => ({
  formats: numberedOf(),
  fonts: numberedOf(FIRST_FONT),
  fills: numberedOf(...FIRST_FILLS),
  borders: numberedOf(borderXmlOf("", "")),
  looks: numberedOf(FIRST_LOOK),
  texts: numberedOf(),
  usedTexts: 0,
});

function numberIn(numbered: Numbered, xml: string): number {
  const number = numbered.get(xml) ?? numbered.size;
  numbered.set(xml, number);
  return number;
}

const fontXmlOf = (font: Font, tag: "font" | "rPr", nameTag: "name" | "rFont"): string =>
  `<${tag}>${font.bold ? "<b/>" : ""}${font.italic ? "<i/>" : ""}` +
  (font.color === undefined ? "" : `<color ${opaqueColorOf(font.color)}/>`) +
  `<sz val="${font.size}"/><${nameTag} val="${markupOf(font.name)}"/></${tag}>`;

const fillXmlOf = (color: string): string =>
  `<fill><patternFill patternType="solid"><fgColor ${opaqueColorOf(color)}/></patternFill></fill>`;

function lineXmlOf(side: "top" | "bottom", style: "medium" | "thin", color: string | undefined): string {
  return color === undefined ? "" : `<${side} style="${style}"><color ${opaqueColorOf(color)}/></${side}>`;
}

function formatNumberOf(styles: Styles, format: string | undefined): number {
  if (format === undefined) {
    return 0;
  }
  return KNOWN_FORMATS.get(format) ?? FIRST_OWN_FORMAT + numberIn(styles.formats, format);
}

function alignmentXmlOf({ horizontal, isAtTop, wraps }: NonNullable<CellLook["alignment"]>): string {
  return `<alignment horizontal="${horizontal}"${isAtTop ? ' vertical="top"' : ""}${wraps ? ' wrapText="1"' : ""}/>`;
}

/** The number of a look, which a cell names. */
export function lookNumberOf(styles: Styles, look: CellLook): number {
  const format = formatNumberOf(styles, look.format);
  const font = look.font === undefined ? 0 : numberIn(styles.fonts, fontXmlOf(look.font, "font", "name"));
  const lines = [
    lineXmlOf("top", "medium", look.lineAbove),
    lineXmlOf("bottom", "thin", look.lineBelow),
  ] as const;
  const border = numberIn(styles.borders, borderXmlOf(...lines));
  const fill = look.fill === undefined ? 0 : numberIn(styles.fills, fillXmlOf(look.fill));
  const applied = Object.entries({ NumberFormat: format, Font: font, Fill: fill, Border: border })
    .filter(([, number]) => number > 0)
    .map(([what]) => ` apply${what}="1"`)
    .join("");
  const start = `<xf numFmtId="${format}" fontId="${font}" fillId="${fill}" borderId="${border}" xfId="0"${applied}`;
  const xml = look.alignment
    ? `${start} applyAlignment="1">${alignmentXmlOf(look.alignment)}</xf>`
    : `${start}/>`;
  return numberIn(styles.looks, xml);
}

const runXmlOf = ({ text, font }: TextRun): string =>
  `<r>${fontXmlOf(font, "rPr", "rFont")}${textXmlOf(text)}</r>`;

/** The number of a text, which a cell names. A text of runs has a font for each. */
export function textNumberOf(styles: Styles, text: string | readonly TextRun[]): number {
  styles.usedTexts += 1;
  const isPlain = typeof text === "string" || text.length === 0;
  const xml = isPlain ? textXmlOf(text.toString()) : text.map(runXmlOf).join("");
  return numberIn(styles.texts, `<si>${xml}</si>`);
}

export const textsXmlOf = ({ texts, usedTexts }: Styles): string =>
  `<sst xmlns="${MAIN}" count="${usedTexts}" uniqueCount="${texts.size}">${[...texts.keys()].join("")}</sst>`;

const listXmlOf = (tag: string, numbered: Numbered): string =>
  `<${tag} count="${numbered.size}">${[...numbered.keys()].join("")}</${tag}>`;

function formatsXmlOf(formats: Numbered): string {
  const formatXmlOf = ([format, number]: [string, number]): string =>
    `<numFmt numFmtId="${FIRST_OWN_FORMAT + number}" formatCode="${markupOf(format)}"/>`;
  const xml = [...formats].map(formatXmlOf).join("");
  return xml && `<numFmts count="${formats.size}">${xml}</numFmts>`;
}

export const stylesXmlOf = ({ formats, fonts, fills, borders, looks }: Styles): string =>
  `<styleSheet xmlns="${MAIN}">${formatsXmlOf(formats)}${listXmlOf("fonts", fonts)}${listXmlOf("fills", fills)}` +
  `${listXmlOf("borders", borders)}<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>` +
  `</cellStyleXfs>${listXmlOf("cellXfs", looks)}<cellStyles count="1">` +
  '<cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>';

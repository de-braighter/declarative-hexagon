// The measures that Word and Excel share, so that one document looks alike in both.
import type { DocumentModel, Run } from "@de-braighter/hexagon-documents";

/** Turns the model of a document into the bytes of a file. */
export type Renderer = (document: DocumentModel) => Promise<Uint8Array>;

/** The text of headers and footers: its size in points and its colour. */
export const SMALL_SIZE = 8;
export const SMALL_COLOR = "666666";
/** The colour of the label of a field. */
export const LABEL_COLOR = "666666";
/** The colour of the line between two rows of a table. */
export const RULE_COLOR = "CCCCCC";
export const WHITE = "FFFFFF";
/** Millimetres between the cells of a row. */
export const GAP = 5;
export const MILLIMETRES_PER_INCH = 25.4;
/** A screen counts 96 pixels to the inch. */
export const PIXELS_PER_INCH = 96;
/** The size of a heading of level 1, 2 and 3, as a multiple of the size of the text. */
const HEADING_SCALES = [1.8, 1.35, 1.1] as const;
const SMALLEST_HEADING_SCALE = 1.1;

export const headingScaleOf = (level: number): number => HEADING_SCALES[level - 1] ?? SMALLEST_HEADING_SCALE;

/** A header and a footer stand half way into their margin. */
export const bandMarginOf = (margin: number): number => margin / 2;

const HEX_COLOR = /^#?([0-9A-Fa-f]{6})$/;

/**
 * The colour as six hexadecimal digits. A file takes no other form, and Excel would store a name
 * of a colour unread, so another form is refused here.
 */
export function hexColorOf(color: string): string {
  const [, digits] = HEX_COLOR.exec(color) ?? [];
  if (digits === undefined) {
    throw new Error(`the colour "${color}" of the theme is not six hexadecimal digits, such as 1F3A5F`);
  }
  return digits;
}

/** The document with the colour of its theme in the one form that a file takes. */
export const withHexColor = (document: DocumentModel): DocumentModel => ({
  ...document,
  theme: { ...document.theme, color: hexColorOf(document.theme.color) },
});

export const plainTextOf = (runs: readonly Run[]): string => runs.map((run) => run.text).join("");

export const sumOf = (numbers: readonly number[]): number => numbers.reduce((sum, number) => sum + number, 0);

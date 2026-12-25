// The measures that Word and Excel share. Those that a page of HTML shares too stand in the model's
// package, and pass through here.
import type { DocumentModel } from "@de-braighter/hexagon-documents";

export {
  GAP,
  headingScaleOf,
  hexColorOf,
  LABEL_COLOR,
  MILLIMETRES_PER_INCH,
  PIXELS_PER_INCH,
  plainTextOf,
  RULE_COLOR,
  SMALL_COLOR,
  SMALL_SIZE,
  WHITE,
  withHexColor,
} from "@de-braighter/hexagon-documents";

/** Turns the model of a document into the bytes of a file. */
export type Renderer = (document: DocumentModel) => Promise<Uint8Array>;

/** A header and a footer stand half way into their margin. */
export const bandMarginOf = (margin: number): number => margin / 2;

export const sumOf = (numbers: readonly number[]): number => numbers.reduce((sum, number) => sum + number, 0);

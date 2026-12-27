// The public surface: build the model of a document from a definition and its data, or judge a
// definition before any data is there.
export { build, Expressions, judge, type Options, type Source } from "./build.ts";
export { check, type Trials, tryDefinition } from "./check.ts";
export { isNumeric, MONEY_DIGITS, shownTextOf } from "./format.ts";
export { readImage } from "./image.ts";
export { jsonOf } from "./json.ts";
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
} from "./measures.ts";
export type * from "./model.ts";
export { Align, BlockKind, Format, ImageType, PageMark, PageSize } from "./model.ts";
export { refuseTooDeep } from "./record.ts";
export { Kind, OPEN, readShape, type Shape } from "./shape.ts";

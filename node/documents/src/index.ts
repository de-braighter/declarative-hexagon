// The public surface: build the model of a document from a definition and its data, or judge a
// definition before any data is there.
export { build, Expressions, judge, type Options, type Source } from "./build.ts";
export { check } from "./check.ts";
export { isNumeric, MONEY_DIGITS, shownTextOf } from "./format.ts";
export { readImage } from "./image.ts";
export { jsonOf } from "./json.ts";
export type * from "./model.ts";
export { Align, BlockKind, Format, ImageType, PageMark, PageSize } from "./model.ts";
export { Kind, readShape, type Shape } from "./shape.ts";

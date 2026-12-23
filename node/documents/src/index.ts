// The public surface: build the model of a document from a definition and its data, or judge a definition without data.
export { build, Expressions, judge, type Options, type Source } from "./build.ts";
export { check } from "./check.ts";
export { readImage } from "./image.ts";
export { jsonOf } from "./json.ts";
export type { Block, Cell, Doc, Theme } from "./model.ts";
export { readShape, type Shape } from "./shape.ts";

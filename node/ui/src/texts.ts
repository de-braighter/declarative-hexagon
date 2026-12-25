import { lstatSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { type Declarations, isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import type { ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";

/** The largest text, in bytes. */
const MAX_BYTES = 65_536;
/** The name of a file of text, as the schema of ui.yaml allows it: below the folder of ui.yaml, never above. */
const NAME = /^[A-Za-z0-9_-]+(\/[A-Za-z0-9_-]+)*\.md$/;
const PATH = /^\/[a-z0-9][a-z0-9-]*$/;
/** Java decodes a text strictly, so a byte that is no UTF-8 refuses it. */
const UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

/**
 * Puts the pages of text of ui.yaml into the view, each read from a file beside it. A text is a file of its own, never
 * a link, of at most 64 KiB of UTF-8, and its path is none of the contract's. A member of the wrong form is left out,
 * since the schema of ui.yaml names it already.
 */
export const putTexts = (
  view: ViewObject,
  differences: Json,
  declarations: Declarations,
  problems: string[],
): void => {
  const texts = memberAt(differences, "texts");
  if (!isObject(texts)) {
    return;
  }
  const shown = membersOf(texts).map(([path, own]) => textOf(declarations, problems, path, own));
  view.texts = shown.filter((text): text is ViewObject => text !== undefined);
};

const textOf = (
  declarations: Declarations,
  problems: string[],
  path: string,
  own: Json,
): ViewObject | undefined => {
  const where = `ui: texts: ${path}`;
  const title = memberAt(own, "title");
  const name = memberAt(own, "text");
  if (!PATH.test(path) || typeof title !== "string" || typeof name !== "string") {
    return undefined;
  }
  if (declarations.resources.has(path)) {
    problems.push(`${where}: the contract has a resource there`);
    return undefined;
  }
  if (!NAME.test(name) || declarations.ui === undefined) {
    return undefined;
  }
  const read = contentOf(resolve(dirname(declarations.ui)), name);
  if (typeof read !== "string") {
    problems.push(`${where}: ${name} ${read.problem}`);
    return undefined;
  }
  return { path, title, text: read };
};

/** The words of the file, or what keeps a page from them. */
const contentOf = (folder: string, name: string): string | { readonly problem: string } => {
  let file = folder;
  for (const segment of name.split("/")) {
    file = join(file, segment);
    if (isLink(file)) {
      return { problem: "is a link, and a text is a file only" };
    }
  }
  if (!isFile(file)) {
    return { problem: "is no file" };
  }
  try {
    if (lstatSync(file).size > MAX_BYTES) {
      return { problem: `is larger than ${MAX_BYTES} bytes` };
    }
    return UTF8.decode(readFileSync(file));
  } catch (error) {
    return { problem: error instanceof TypeError ? "is not UTF-8" : "cannot be read" };
  }
};

const isLink = (file: string): boolean =>
  lstatSync(file, { throwIfNoEntry: false })?.isSymbolicLink() === true;
const isFile = (file: string): boolean => lstatSync(file, { throwIfNoEntry: false })?.isFile() === true;

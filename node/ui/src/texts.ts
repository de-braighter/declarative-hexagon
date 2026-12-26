import { type ApplicationFile, isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import { besideFileOf, isUnread, type Unread } from "./beside-file.ts";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";
import { uiFileOf } from "./ui-file.ts";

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
export const putTexts = (view: ViewObject, differences: Json, drawing: Drawing): void => {
  const texts = memberAt(differences, "texts");
  if (!isObject(texts)) {
    return;
  }
  const shown = membersOf(texts).map(([path, own]) => textOf(drawing, path, own));
  view.texts = shown.filter((text): text is ViewObject => text !== undefined);
};

const textOf = (
  { declarations, place, problems }: Drawing,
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
  const ui = uiFileOf(declarations);
  if (!NAME.test(name) || ui === undefined) {
    return undefined;
  }
  const read = textOfFile(ui, name);
  if (typeof read !== "string") {
    problems.push(`${where}: ${name} ${read.problem}`);
    return undefined;
  }
  return { path: place + path, title, text: read };
};

/** The words of the file, or what keeps a page from them. */
const textOfFile = (ui: ApplicationFile, name: string): string | Unread => {
  const read = besideFileOf(ui, name, MAX_BYTES);
  if (isUnread(read)) {
    return read;
  }
  try {
    return UTF8.decode(read);
  } catch {
    return { problem: "is not UTF-8" };
  }
};

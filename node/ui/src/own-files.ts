import { isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import { BESIDE_NAME, besideFileOf, isUnread } from "./beside-file.ts";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";
import { uiFileOf } from "./ui-file.ts";

/** The largest file of one's own, in bytes. */
const MAX_BYTES = 1_048_576;
const TYPES: ReadonlyMap<string, string> = new Map([
  ["css", "text/css; charset=utf-8"],
  ["js", "text/javascript; charset=utf-8"],
  ["svg", "image/svg+xml"],
  ["png", "image/png"],
  ["webp", "image/webp"],
]);
const ELEMENT = /^[a-z][a-z0-9]*(-[a-z0-9]+)+$/;
/** The names with a hyphen that HTML keeps for itself, so no custom element may take them. */
const KEPT: readonly string[] = [
  "annotation-xml",
  "color-profile",
  "font-face",
  "font-face-src",
  "font-face-uri",
  "font-face-format",
  "font-face-name",
  "missing-glyph",
];
const LOOKS: readonly (readonly [string, readonly string[]])[] = [
  ["style", ["css"]],
  ["logo", ["svg", "png", "webp"]],
];

/** One file of the application's own, as the page serves it. */
export interface OwnFile {
  readonly contentType: string;
  readonly content: Uint8Array;
}

/**
 * Puts the look of the application's own into the view, a style and a logo. Each is a file beside ui.yaml, which the
 * page serves in a folder of its own. A member of the wrong form is left out, since the schema of ui.yaml names it
 * already.
 */
export const putLook = (view: ViewObject, differences: Json, drawing: Drawing): void => {
  const look = memberAt(differences, "look");
  if (isObject(look)) {
    const shown: ViewObject = {};
    for (const [member, endings] of LOOKS) {
      const address = addressOf(drawing, `ui: look: ${member}`, memberAt(look, member), endings);
      if (address !== undefined) {
        shown[member] = address;
      }
    }
    view.look = shown;
  }
};

/** Puts the custom elements of the application's own into the view, which a page shows on an item, each from its file. */
export const putParts = (view: ViewObject, differences: Json, drawing: Drawing): void => {
  const parts = memberAt(differences, "parts");
  if (isObject(parts)) {
    view.parts = membersOf(parts)
      .map(([name, file]) => partOf(drawing, name, file))
      .filter((part): part is ViewObject => part !== undefined);
  }
};

const partOf = (drawing: Drawing, name: string, file: Json): ViewObject | undefined => {
  const where = `ui: parts: ${name}`;
  if (!ELEMENT.test(name)) {
    return undefined;
  }
  if (KEPT.includes(name)) {
    drawing.problems.push(`${where}: HTML keeps this name for itself`);
    return undefined;
  }
  const address = addressOf(drawing, where, file, ["js"]);
  return address === undefined ? undefined : { name, script: address };
};

/** The address of the file below the start of the page, or none if it cannot be served. */
const addressOf = (
  drawing: Drawing,
  where: string,
  name: Json | undefined,
  endings: readonly string[],
): string | undefined => {
  const ui = uiFileOf(drawing.declarations);
  if (typeof name !== "string" || !BESIDE_NAME.test(name) || ui === undefined) {
    return undefined;
  }
  const ending = name.slice(name.lastIndexOf(".") + 1);
  const contentType = TYPES.get(ending);
  if (!endings.includes(ending) || contentType === undefined) {
    return undefined;
  }
  const read = besideFileOf(ui, name, MAX_BYTES);
  if (isUnread(read)) {
    drawing.problems.push(`${where}: ${name} ${read.problem}`);
    return undefined;
  }
  const address = drawing.ownFolder + name;
  drawing.ownFiles.set(address, { contentType, content: read });
  return address;
};

import { type Declarations, isObject, type Json, membersOf } from "@de-braighter/hexagon-core";
import { BESIDE_NAME, besideFileOf, isUnread } from "./beside-file.ts";
import type { ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";

/** Where the page serves the files of its own, below its start. */
const FOLDER = "own/";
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

/** What the look and the parts are drawn from, and where the files they name go. */
export interface OwnSource {
  readonly declarations: Declarations;
  readonly problems: string[];
  readonly files: Map<string, OwnFile>;
}

/**
 * Puts the look and the parts of the application's own into the view: a style, a logo, and custom elements that a page
 * shows on an item. Each is a file beside ui.yaml, which the page serves below own/. A member of the wrong form is
 * left out, since the schema of ui.yaml names it already.
 */
export const putOwn = (view: ViewObject, differences: Json, source: OwnSource): void => {
  const look = memberAt(differences, "look");
  if (isObject(look)) {
    const shown: ViewObject = {};
    for (const [member, endings] of LOOKS) {
      const address = addressOf(source, `ui: look: ${member}`, memberAt(look, member), endings);
      if (address !== undefined) {
        shown[member] = address;
      }
    }
    view.look = shown;
  }
  const parts = memberAt(differences, "parts");
  if (isObject(parts)) {
    view.parts = membersOf(parts)
      .map(([name, file]) => partOf(source, name, file))
      .filter((part): part is ViewObject => part !== undefined);
  }
};

const partOf = (source: OwnSource, name: string, file: Json): ViewObject | undefined => {
  const where = `ui: parts: ${name}`;
  if (!ELEMENT.test(name)) {
    return undefined;
  }
  if (KEPT.includes(name)) {
    source.problems.push(`${where}: HTML keeps this name for itself`);
    return undefined;
  }
  const address = addressOf(source, where, file, ["js"]);
  return address === undefined ? undefined : { name, script: address };
};

/** The address of the file below the start of the page, or none if it cannot be served. */
const addressOf = (source: OwnSource, where: string, name: Json | undefined, endings: readonly string[]) => {
  if (typeof name !== "string" || !BESIDE_NAME.test(name) || source.declarations.ui === undefined) {
    return undefined;
  }
  const ending = name.slice(name.lastIndexOf(".") + 1);
  const contentType = TYPES.get(ending);
  if (!endings.includes(ending) || contentType === undefined) {
    return undefined;
  }
  const read = besideFileOf(source.declarations.ui, name, MAX_BYTES);
  if (isUnread(read)) {
    source.problems.push(`${where}: ${name} ${read.problem}`);
    return undefined;
  }
  source.files.set(FOLDER + name, { contentType, content: read });
  return FOLDER + name;
};

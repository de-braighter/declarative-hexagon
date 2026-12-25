import { lstatSync, readdirSync, readFileSync, realpathSync, statSync } from "node:fs";
import { join } from "node:path";
import type { Drawn, DrawnFile } from "./page-files.ts";

/** What a browser has to be told about a file, by its ending in small letters, as Java's UiPages names it. */
const TYPES_BY_ENDING: ReadonlyMap<string, string> = new Map([
  ["html", "text/html; charset=utf-8"],
  ["css", "text/css; charset=utf-8"],
  ["js", "text/javascript; charset=utf-8"],
  ["mjs", "text/javascript; charset=utf-8"],
  ["json", "application/json"],
  ["txt", "text/plain; charset=utf-8"],
  ["svg", "image/svg+xml"],
  ["png", "image/png"],
  ["jpg", "image/jpeg"],
  ["webp", "image/webp"],
  ["ico", "image/x-icon"],
  ["woff2", "font/woff2"],
  ["ttf", "font/ttf"],
]);

const INDEX = "index.html";

/** The files that the application answers itself, so a folder must not hold them. */
const OWN_NAMES = new Set(["app.json", "person.json"]);

/** The page of a folder, or the words why the folder is no page. */
export type FolderPage = { readonly drawn: Drawn } | { readonly problem: string };

/** How one entry of the folder is judged: a folder to pass, a file of a page with its type, or a refusal. */
type Judged = { readonly folder: true } | { readonly type: string } | { readonly problem: string };

/**
 * The page of somebody else's folder, read once, now. The files are judged in the order of their names, so the first
 * that is refused is the same in every build. Whatever else lies there was not meant for everybody, and neither is
 * what a link leads to.
 *
 * @param given the folder as the start names it; every problem repeats it as Java's Path writes it
 */
export const pageOfFolder = (given: string): FolderPage => {
  const folder = javaPathTextOf(given);
  // Java's Path.of("") is the working folder, so an empty text names it too.
  const place = given === "" ? "." : given;
  if (!isFolder(place)) {
    return { problem: `${folder} is no folder` };
  }
  const root = realpathSync(place);
  const drawn = new Map<string, DrawnFile>();
  for (const name of namesBelow(root, "").sort()) {
    const judged = judgedOf(folder, root, name);
    if ("problem" in judged) {
      return judged;
    }
    if ("type" in judged) {
      drawn.set(name === INDEX ? "" : name, {
        contentType: judged.type,
        content: readFileSync(join(root, name)),
      });
    }
  }
  return drawn.has("") ? { drawn } : { problem: `${folder} has no ${INDEX}` };
};

/** A path as Java's Path.of writes it on Unix: without a repeated slash, and without one at the end but for the root. */
const javaPathTextOf = (given: string): string => given.replace(/\/{2,}/g, "/").replace(/(.)\/$/, "$1");

/** Whether the path leads to a folder, also through a link, as Files.isDirectory asks it. */
const isFolder = (given: string): boolean =>
  statSync(given, { throwIfNoEntry: false })?.isDirectory() ?? false;

/** Every entry below a folder by its name from the root, with folders but without following a link. */
const namesBelow = (root: string, within: string): string[] => {
  const nameOf = (entry: string): string => (within === "" ? entry : `${within}/${entry}`);
  return readdirSync(join(root, within)).flatMap((entry) => namesOf(root, nameOf(entry)));
};

const namesOf = (root: string, name: string): string[] =>
  lstatSync(join(root, name)).isDirectory() ? [name, ...namesBelow(root, name)] : [name];

/** How an entry of the folder is judged, in Java's order of its checks. */
const judgedOf = (folder: string, root: string, name: string): Judged => {
  const entry = lstatSync(join(root, name));
  if (entry.isDirectory()) {
    return { folder: true };
  }
  if (entry.isSymbolicLink()) {
    return { problem: `${folder}: ${name} is a link, and a page has files only` };
  }
  const type = typeOf(name);
  if (type === undefined || `/${name}`.includes("/.") || !entry.isFile()) {
    return { problem: `${folder}: ${name} is no file of a page` };
  }
  return OWN_NAMES.has(name) ? { problem: `${folder}: ${name} comes from the application` } : { type };
};

/** The type of a file by its ending, or none for a name without a dot or with another ending. */
const typeOf = (name: string): string | undefined => {
  const dot = name.lastIndexOf(".");
  return dot < 0 ? undefined : TYPES_BY_ENDING.get(name.slice(dot + 1).toLowerCase());
};

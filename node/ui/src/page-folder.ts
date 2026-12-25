import { lstatSync, readdirSync, readFileSync, realpathSync } from "node:fs";
import { join } from "node:path";
import type { Drawn } from "./page-files.ts";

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

/**
 * The page of somebody else's folder, read once, now. The files are judged in the order of their names, so the first
 * that is refused is the same in every build. Whatever else lies there was not meant for everybody, and neither is
 * what a link leads to.
 *
 * @param folder as the start names it, which every problem repeats
 */
export const pageOfFolder = (folder: string): FolderPage => {
  const root = realpathSync(folder);
  const drawn = new Map<string, { contentType: string; content: Uint8Array }>();
  for (const name of namesBelow(root, "").sort()) {
    const problem = problemOf(folder, root, name);
    if (problem !== undefined) {
      return { problem };
    }
    const path = join(root, name);
    if (!lstatSync(path).isDirectory()) {
      drawn.set(name === INDEX ? "" : name, { contentType: typeOf(name) ?? "", content: readFileSync(path) });
    }
  }
  return drawn.has("") ? { drawn } : { problem: `${folder} has no ${INDEX}` };
};

/** Every entry below a folder by its name from the root, with folders but without following a link. */
const namesBelow = (root: string, within: string): string[] =>
  readdirSync(join(root, within)).flatMap((entry) =>
    namesOf(root, within === "" ? entry : `${within}/${entry}`),
  );

const namesOf = (root: string, name: string): string[] =>
  lstatSync(join(root, name)).isDirectory() ? [name, ...namesBelow(root, name)] : [name];

/** Why an entry of the folder is no file of a page, in Java's order of its checks; none for a folder. */
const problemOf = (folder: string, root: string, name: string): string | undefined => {
  const entry = lstatSync(join(root, name));
  if (entry.isDirectory()) {
    return undefined;
  }
  if (entry.isSymbolicLink()) {
    return `${folder}: ${name} is a link, and a page has files only`;
  }
  if (typeOf(name) === undefined || `/${name}`.includes("/.") || !entry.isFile()) {
    return `${folder}: ${name} is no file of a page`;
  }
  return OWN_NAMES.has(name) ? `${folder}: ${name} comes from the application` : undefined;
};

/** The type of a file by its ending, or none for a name without a dot or with another ending. */
const typeOf = (name: string): string | undefined => {
  const dot = name.lastIndexOf(".");
  return dot < 0 ? undefined : TYPES_BY_ENDING.get(name.slice(dot + 1).toLowerCase());
};

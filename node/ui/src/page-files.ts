import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { NumberForm, textOfJsonIn } from "@de-braighter/hexagon-core";
import { httpPathsOf } from "./view.ts";
import { type PlacedFile, wholeViewOf } from "./whole-view.ts";

/** Where the pages of an application begin. */
export const START = "/ui/";

/** The file that a page reads to know who has it open, which the driving adapter answers for each request. */
export const PERSON = "person.json";
/** The file that holds the view. */
export const VIEW = "app.json";

/** One file as it is sent, or the answer about the person, which only the request can give. */
/** One file of a page as it is sent. */
export interface DrawnFile {
  readonly contentType: string;
  readonly content: Uint8Array;
}

export type PageFile = DrawnFile | typeof PERSON_FILE;

/** Stands for the answer of who asks, as Java's Pages.PERSON does. */
export const PERSON_FILE = { person: true } as const;

/** The files of a page by their path below the start; "" is the start page itself. */
export type Drawn = ReadonlyMap<string, DrawnFile>;

/** The browser files that every build shares, at the root of the repository. */
const OWN_FOLDER = new URL("../../../ui/", import.meta.url);

const OWN_FILES: readonly (readonly [string, string, string])[] = [
  ["", "index.html", "text/html; charset=utf-8"],
  ["ui.css", "ui.css", "text/css; charset=utf-8"],
  ["ui.js", "ui.js", "text/javascript; charset=utf-8"],
  ["fields.js", "fields.js", "text/javascript; charset=utf-8"],
  ["layout.js", "layout.js", "text/javascript; charset=utf-8"],
  ["words.js", "words.js", "text/javascript; charset=utf-8"],
  ["lists.js", "lists.js", "text/javascript; charset=utf-8"],
  ["start.js", "start.js", "text/javascript; charset=utf-8"],
  ["own.js", "own.js", "text/javascript; charset=utf-8"],
  ["files.js", "files.js", "text/javascript; charset=utf-8"],
  ["pictures.js", "pictures.js", "text/javascript; charset=utf-8"],
];

/** The page that this project draws. */
export const ownPage = (): Drawn => new Map(OWN_FILES.map(servedFileOf));

/** One file of the page that this project draws, by its path. */
const servedFileOf = ([path, file, contentType]: readonly [string, string, string]): [
  string,
  Exclude<PageFile, typeof PERSON_FILE>,
] => [path, { contentType, content: readFileSync(fileURLToPath(new URL(file, OWN_FOLDER))) }];

/** The files of the pages, by their path, and the mistakes of ui.yaml with their places. */
export interface PageFiles {
  readonly files: ReadonlyMap<string, PageFile>;
  readonly problems: readonly string[];
}

/**
 * A page for every resource of the contracts, below /ui/. The browser gets a view of the declarations and draws
 * it. An application that lives on messages only has nobody to show a page to, so it has none.
 * @param application the weave files it is made of. The first one speaks for the whole application, and the others are
 *   its parts in the order in which the files name them
 */
export const pageFilesOf = (application: readonly PlacedFile[], drawn: Drawn): PageFiles => {
  const [first, ...others] = application;
  if (first === undefined || application.every((placed) => httpPathsOf(placed.declarations).length === 0)) {
    return { files: new Map(), problems: [] };
  }
  const { view, ownFiles, problems } = wholeViewOf(first, others);
  const files = new Map<string, PageFile>([...drawn].map(([path, file]) => [START + path, file]));
  for (const [path, file] of ownFiles) {
    files.set(START + path, file);
  }
  files.set(START + PERSON, PERSON_FILE);
  const json = textOfJsonIn(view, NumberForm.scientific);
  files.set(START + VIEW, { contentType: "application/json", content: new TextEncoder().encode(json) });
  return { files, problems };
};

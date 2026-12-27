import { type Declarations, isList, type Json } from "@de-braighter/hexagon-core";
import { differencesOf } from "./differences.ts";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";
import type { OwnFile } from "./own-files.ts";
import { uiFileOf } from "./ui-file.ts";
import { httpPathsOf, partViewOf, viewOf } from "./view.ts";
import { wordsOf } from "./words.ts";

/** One weave file of an application, and where the outside reaches its resources. */
export interface PlacedFile {
  /** The weave file, or none where nobody knows it. */
  readonly weaveFile?: string;
  /** The name of the part, such as library, or lending.library for a part of a part, or empty for the outermost file. */
  readonly name: string;
  /** What stands before the paths of its contract, such as /library, or empty where they stay as they are. */
  readonly place: string;
  readonly declarations: Declarations;
}

/** One view of an application, with the files of its own that the view names and the mistakes found on the way. */
export interface WholeView {
  readonly view: ViewObject;
  readonly ownFiles: ReadonlyMap<string, OwnFile>;
  readonly problems: readonly string[];
}

/** Where the page serves the files of an application's own, below its start. */
const OWN = "own";
/** The title of an application whose files give it none, not even by the name of a folder. */
const UNTITLED = "Application";

/** What the files drawn so far have come to. */
interface Drawn {
  readonly view: ViewObject;
  readonly ownFiles: Map<string, OwnFile>;
  /** The paths of all resources that the outside reaches, and of the texts shown so far. An address shows one of them. */
  readonly addresses: Set<string>;
}

/**
 * Draws every file as it reads by itself, and says what does not fit together. The first file speaks for the whole:
 * its title, its words, its look and its start page. Each part adds what is its own: the pages of its resources, its
 * texts and its elements.
 */
export const wholeViewOf = (first: PlacedFile, others: readonly PlacedFile[]): WholeView => {
  const addresses = new Set([first, ...others].flatMap(addressesOf));
  const { differences, problems } = differencesOf(uiFileOf(first.declarations));
  const words = memberAt(differences, "words");
  const drawing = drawingOf(first, differences, words, `${OWN}/`, problems);
  const view = viewOf(drawing, differences, first.declarations.title ?? folderTitleOf(first));
  const drawn = { view, ownFiles: drawing.ownFiles, addresses };
  claimTexts(drawn, view, drawing.problems);
  const ofOthers = others.flatMap((placed) => problemsOfPart(drawn, placed, words));
  return { view, ownFiles: drawn.ownFiles, problems: [...problemsIn(first, drawing.problems), ...ofOthers] };
};

const addressesOf = ({ declarations, place }: PlacedFile): readonly string[] =>
  httpPathsOf(declarations).map((path) => place + path);

/** Draws a part into the view of the whole, and says what is wrong with it. */
const problemsOfPart = (drawn: Drawn, placed: PlacedFile, words: Json | undefined): readonly string[] => {
  const { differences, problems } = differencesOf(uiFileOf(placed.declarations));
  // Two parts may bring files of the same name, so each has a folder of its own.
  const drawing = drawingOf(placed, differences, words, `${OWN}-${placed.name}/`, problems);
  const part = partViewOf(drawing, differences);
  claimTexts(drawn, part, drawing.problems);
  append(drawn.view, "pages", listAt(part, "pages"));
  append(drawn.view, "texts", listAt(part, "texts"));
  append(drawn.view, "parts", newElementsOf(drawn, part, drawing));
  for (const [path, file] of drawing.ownFiles) {
    drawn.ownFiles.set(path, file);
  }
  return problemsIn(placed, drawing.problems);
};

const drawingOf = (
  { declarations, place }: PlacedFile,
  differences: Json,
  words: Json | undefined,
  ownFolder: string,
  problems: readonly string[],
): Drawing => {
  const parts = memberAt(differences, "parts");
  return {
    declarations,
    place,
    problems: [...problems],
    ownFolder,
    ownFiles: new Map(),
    ...(words === undefined ? {} : { words }),
    ...(parts === undefined ? {} : { parts }),
  };
};

/** The name of the folder, for a file that is only made of parts and so has no contract with a title. */
const folderTitleOf = ({ weaveFile, declarations }: PlacedFile): string | undefined => {
  if (weaveFile === undefined) {
    return undefined;
  }
  const { basename, dirname, resolve } = declarations.files.paths;
  const folder = basename(dirname(resolve(weaveFile)));
  return folder === "" ? UNTITLED : wordsOf(folder);
};

const claimTexts = (drawn: Drawn, shown: ViewObject, problems: string[]): void => {
  for (const text of listAt(shown, "texts")) {
    const path = String(memberAt(text, "path"));
    if (drawn.addresses.has(path)) {
      problems.push(`ui: texts: ${path}: the application has another page there`);
    }
    drawn.addresses.add(path);
  }
};

/** The elements that the view does not have yet. A browser takes a name once, so two parts may share an equal one. */
const newElementsOf = (drawn: Drawn, part: ViewObject, drawing: Drawing): readonly Json[] => {
  const known = new Map(listAt(drawn.view, "parts").map((one) => [memberAt(one, "name"), one]));
  const isNew = (element: Json): boolean => {
    const name = memberAt(element, "name");
    const same = known.get(name);
    if (same !== undefined && !isSameFile(fileOf(drawn.ownFiles, same), fileOf(drawing.ownFiles, element))) {
      drawing.problems.push(
        `ui: parts: ${String(name)}: another part of the application has another element of this name`,
      );
    }
    return same === undefined;
  };
  return listAt(part, "parts").filter(isNew);
};

const fileOf = (files: ReadonlyMap<string, OwnFile>, element: Json): OwnFile | undefined =>
  files.get(String(memberAt(element, "script")));

const isSameFile = (one: OwnFile | undefined, other: OwnFile | undefined): boolean =>
  one !== undefined && other !== undefined && Buffer.compare(one.content, other.content) === 0;

const listAt = (view: ViewObject, member: string): readonly Json[] => {
  const list = view[member];
  return isList(list) ? list : [];
};

const append = (view: ViewObject, member: string, added: readonly Json[]): void => {
  if (added.length > 0) {
    view[member] = [...listAt(view, member), ...added];
  }
};

/** The problems with the part they are in. A field that is also a search is looked at twice. */
const problemsIn = ({ name }: PlacedFile, problems: readonly string[]): readonly string[] => {
  const where = name === "" ? "" : `in part ${name}: `;
  return [...new Set(problems)].map((problem) => where + problem);
};

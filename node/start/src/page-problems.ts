import type { ReadApplication } from "@de-braighter/hexagon-core";
import { isAtOrBelow } from "@de-braighter/hexagon-rest";
import { type Drawn, type PageFiles, type PlacedFile, pageFilesOf } from "@de-braighter/hexagon-ui";
import { httpPathsOf, pathsBesideOf } from "./paths.ts";

/**
 * The problems of the page of one file by itself, in Java's order: the mistakes of ui.yaml and the view, then each
 * resource of the outermost file whose path a file of the pages takes.
 */
export const pageProblemsOf = (application: ReadApplication, drawn: Drawn): readonly string[] => {
  const { declarations, name } = application;
  const pages = pageFilesOf([{ name: "", place: "", declarations }], drawn);
  const taken = name === "" ? takenProblemsOf(pages, httpPathsOf(declarations)) : [];
  return [...pages.problems, ...taken];
};

/** The pages of the whole application, once every file is right by itself, with what does not fit together. */
export const pagesOfWhole = (application: ReadApplication, drawn: Drawn): PageFiles => {
  const pages = pageFilesOf(placedFilesOf(application, ""), drawn);
  const taken = takenProblemsOf(pages, pathsBesideOf(application));
  return { files: pages.files, problems: [...pages.problems, ...taken] };
};

const takenProblemsOf = (pages: PageFiles, paths: readonly string[]): readonly string[] => {
  const files = [...pages.files.keys()];
  return paths
    .filter((path) => files.some((file) => isAtOrBelow(file, path)))
    .map((path) => `${path}: the application serves its pages under this path`);
};

/** The files that a page shows. One that only wraps a part has nothing to show, so the part stands for it. */
const placedFilesOf = (application: ReadApplication, place: string): readonly PlacedFile[] => {
  const { declarations, file, name, parts } = application;
  const isWrapper =
    parts.size === 1 && declarations.ui === undefined && httpPathsOf(declarations).length === 0;
  const inside = [...parts].flatMap(([partName, part]) =>
    placedFilesOf(part, place + (declarations.parts.get(partName)?.at ?? "")),
  );
  return isWrapper ? inside : [{ weaveFile: file, name, place, declarations }, ...inside];
};

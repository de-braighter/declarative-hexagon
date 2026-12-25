import type { ReadApplication } from "@de-braighter/hexagon-core";
import { isAtOrBelow } from "@de-braighter/hexagon-rest";
import { type Drawn, type PageFiles, pageFilesOf } from "@de-braighter/hexagon-ui";

/** What a part that names a ui.yaml is told: only the whole application serves pages, as in Java. */
export const UI_NEEDS_PAGES = "ui needs pages in the registry";

/** The problems of a part with pages: a part has none, so its ui.yaml cannot be drawn. */
export const partPageProblemsOf = (application: ReadApplication): readonly string[] =>
  application.name !== "" && application.declarations.ui !== undefined ? [UI_NEEDS_PAGES] : [];

/**
 * The pages of the whole application with their problems, in Java's order: the mistakes of ui.yaml and the view,
 * then each resource whose path a file of the pages takes.
 */
export const pagesOf = (application: ReadApplication, drawn: Drawn): PageFiles => {
  const pages = pageFilesOf(application.declarations, drawn);
  const paths = [...pages.files.keys()];
  const taken = [...application.declarations.resources.values()]
    .filter((resource) => resource.http)
    .map((resource) => resource.path)
    .filter((path) => paths.some((file) => isAtOrBelow(file, path)))
    .map((path) => `${path}: the application serves its pages under this path`);
  return { files: pages.files, problems: [...pages.problems, ...taken] };
};

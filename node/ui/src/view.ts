import type { Declarations, Json } from "@de-braighter/hexagon-core";
import { type Drawing, resourceAt, type ViewObject } from "./drawing.ts";
import { memberAt, namesOf, textOrNull } from "./node-text.ts";
import { putOwn } from "./own-files.ts";
import { ownWordOf, putWords } from "./own-words.ts";
import { pageOf } from "./page.ts";
import { putStart } from "./start-page.ts";
import { putTexts } from "./texts.ts";

/**
 * What a page needs to know, and no more. It is public, so it names what goes into it one by one: nothing about
 * tables, columns, hooks, rules or their context. Problems of the differences go to the drawing's problems.
 */
export const viewOf = (given: Drawing, differences: Json): ViewObject => {
  const { declarations } = given;
  const view: ViewObject = { title: textOrNull(differences, "title", declarations.title ?? null) };
  putWords(view, differences, given.problems);
  const words = memberAt(differences, "words");
  const parts = memberAt(differences, "parts");
  const drawing: Drawing = {
    ...given,
    ...(words === undefined ? {} : { words }),
    ...(parts === undefined ? {} : { parts }),
  };
  const ownPages = memberAt(differences, "pages");
  const paths = new Set<string>();
  for (const path of namesOf(ownPages)) {
    if (resourceAt(drawing, path) === undefined) {
      drawing.problems.push(`ui: pages: the contract has no resource ${path}`);
    } else {
      paths.add(path);
    }
  }
  for (const path of httpPathsOf(declarations)) {
    paths.add(path);
  }
  const shownPageOf = (path: string): Json => {
    const resource = resourceAt(drawing, path);
    // Every path here was found among the resources of HTTP.
    return resource === undefined ? null : pageOf(drawing, resource, memberAt(ownPages, path));
  };
  view.pages = [...paths].map(shownPageOf);
  putStart(view, differences, {
    declarations,
    problems: drawing.problems,
    startWord: ownWordOf(drawing, "Start"),
  });
  putTexts(view, differences, declarations, drawing.problems);
  putOwn(view, differences, {
    declarations,
    problems: drawing.problems,
    files: drawing.ownFiles ?? new Map(),
  });
  return view;
};

/** The paths of the resources that the contract offers over HTTP. */
export const httpPathsOf = (declarations: Declarations): readonly string[] =>
  [...declarations.resources.values()].filter((resource) => resource.http).map((resource) => resource.path);

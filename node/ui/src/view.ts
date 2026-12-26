import type { Declarations, Json } from "@de-braighter/hexagon-core";
import { type Drawing, resourceAt, type ViewObject } from "./drawing.ts";
import { memberAt, namesOf, textOrNull } from "./node-text.ts";
import { putLook, putParts } from "./own-files.ts";
import { ownWordOf, putWords } from "./own-words.ts";
import { pageOf } from "./page.ts";
import { putStart } from "./start-page.ts";
import { putTexts } from "./texts.ts";

/**
 * What a page needs to know, and no more, drawn from the file that speaks for the whole application. It is public, so
 * it names what goes into it one by one: nothing about tables, columns, hooks, rules or their context. Problems of the
 * differences go to the drawing's problems.
 * @param title what stands for the title where ui.yaml names none
 */
export const viewOf = (drawing: Drawing, differences: Json, title: string | undefined): ViewObject => {
  const view: ViewObject = { title: textOrNull(differences, "title", title ?? null) };
  putWords(view, differences, drawing.problems);
  putPages(view, differences, drawing);
  putStart(view, differences, {
    declarations: drawing.declarations,
    place: drawing.place,
    problems: drawing.problems,
    startWord: ownWordOf(drawing, "Start"),
  });
  putTexts(view, differences, drawing);
  putLook(view, differences, drawing);
  putParts(view, differences, drawing);
  return view;
};

/** What a part adds to the view of the whole: its pages, its texts and its elements. */
export const partViewOf = (drawing: Drawing, differences: Json): ViewObject => {
  const view: ViewObject = {};
  putPages(view, differences, drawing);
  putTexts(view, differences, drawing);
  putParts(view, differences, drawing);
  return view;
};

const putPages = (view: ViewObject, differences: Json, drawing: Drawing): void => {
  const ownPages = memberAt(differences, "pages");
  const paths = new Set<string>();
  for (const path of namesOf(ownPages)) {
    if (resourceAt(drawing, path) === undefined) {
      drawing.problems.push(`ui: pages: the contract has no resource ${path}`);
    } else {
      paths.add(path);
    }
  }
  for (const path of httpPathsOf(drawing.declarations)) {
    paths.add(path);
  }
  const shownPageOf = (path: string): Json => {
    const resource = resourceAt(drawing, path);
    // Every path here was found among the resources of HTTP.
    return resource === undefined ? null : pageOf(drawing, resource, memberAt(ownPages, path));
  };
  view.pages = [...paths].map(shownPageOf);
};

/** The paths of the resources that the contract offers over HTTP. */
export const httpPathsOf = (declarations: Declarations): readonly string[] =>
  [...declarations.resources.values()].filter((resource) => resource.http).map((resource) => resource.path);

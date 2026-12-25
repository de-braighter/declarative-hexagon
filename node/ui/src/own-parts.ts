import { isList, isObject, type Json } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { hasMember } from "./node-text.ts";

/** The parts that an item of the page shows: only those that ui.yaml names under parts. */
export const addParts = (drawing: Drawing, where: string, own: Json | undefined, page: ViewObject): void => {
  if (!isList(own)) {
    return;
  }
  const named = drawing.parts;
  const shown: string[] = [];
  for (const name of own) {
    if (typeof name !== "string") {
      continue;
    }
    if (isObject(named) && hasMember(named, name)) {
      shown.push(name);
    } else {
      drawing.problems.push(`${where}: parts: there is no part '${name}'`);
    }
  }
  page.parts = shown;
};

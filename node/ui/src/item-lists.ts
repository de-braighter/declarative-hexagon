import { isList, isObject, type Json } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";
import { chosenOf, knowsSearch, listedResourceOf } from "./searches.ts";

/**
 * The lists that an item of the page shows below itself, such as its history: each of a resource that the contract
 * lists, narrowed to what names the item. A member of the wrong form is left out, since the schema names it already.
 */
export const addItemLists = (
  drawing: Drawing,
  where: string,
  own: Json | undefined,
  page: ViewObject,
): void => {
  if (!isList(own)) {
    return;
  }
  const shown = own.map((entry, at) => itemListOf(drawing, `${where}: lists[${at}]`, entry));
  page.lists = shown.filter((entry): entry is ViewObject => entry !== undefined);
};

const itemListOf = (
  { declarations, place, problems }: Drawing,
  where: string,
  own: Json,
): ViewObject | undefined => {
  const [path, by, label] = [memberAt(own, "list"), memberAt(own, "by"), memberAt(own, "label")];
  if (!isObject(own) || typeof path !== "string" || typeof by !== "string") {
    return undefined;
  }
  const resource = listedResourceOf(declarations, path);
  if (resource === undefined) {
    problems.push(`${where}: the contract has no list at ${path}`);
    return undefined;
  }
  if (!knowsSearch(problems, where, resource, by)) {
    return undefined;
  }
  return {
    list: place + path,
    by,
    ...(typeof label === "string" ? { label } : {}),
    where: chosenOf(problems, where, resource, memberAt(own, "where")),
  };
};

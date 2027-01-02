import {
  isTrueAt,
  type Json,
  type JsonObject,
  lastSegmentOf,
  type Resource,
  SearchParameter,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { actionsOf } from "./actions.ts";
import type { Drawing, ViewObject } from "./drawing.ts";
import { fieldOf } from "./field.ts";
import { fieldsOf } from "./fields.ts";
import { addItemLists } from "./item-lists.ts";
import { javaIntAt } from "./java-int.ts";
import { addSections } from "./layout.ts";
import { memberAt, textOr, valueInPlace, visitedValuesOf } from "./node-text.ts";
import { addParts } from "./own-parts.ts";
import { ownWordOf } from "./own-words.ts";
import { addValuesOfSearch } from "./shown-values.ts";
import { wordsOf } from "./words.ts";

/** The items on one page, if the contract allows as many. */
const ITEMS_PER_PAGE = 20;

const PAGING: readonly string[] = [SearchParameter.limit, SearchParameter.offset];

/** The page of one resource: its fields, its list, its search and its actions, with the differences in them. */
export const pageOf = (drawing: Drawing, resource: Resource, own: Json | undefined): ViewObject => {
  const where = `ui: ${resource.path}`;
  const page: ViewObject = {
    path: drawing.place + resource.path,
    title: textOr(own, "title", wordsOf(lastSegmentOf(resource.path))),
    item: textOr(own, "item", wordsOf(resource.name)),
    state: resource.state ?? null,
    operations: resource.operations
      .values()
      .filter((operation) => !operation.isAction)
      .map(segmentOf),
    versioned: resource.versioning.expected,
  };
  if (memberAt(own, "menu") === false) {
    page.menu = false;
  }
  if (resource.files !== undefined) {
    const { properties, maxBytes } = resource.files;
    page.files = { ...Object.fromEntries(properties), maxBytes };
  }
  page.fields = fieldsOf(drawing, {
    where,
    properties: resource.properties,
    schema: resource.schema,
    own: memberAt(own, "fields"),
    without: "id",
    item: resource.properties,
  });
  page.list = listOf(drawing, where, resource, own);
  addSections(drawing, where, own, resource.properties, page);
  page.search = searchOf(drawing, where, resource, own);
  const limit = resource.parameters.get(SearchParameter.limit);
  if (PAGING.every((name) => resource.parameters.has(name))) {
    page.limit = Math.min(ITEMS_PER_PAGE, javaIntAt(memberAt(limit, "schema"), "maximum", ITEMS_PER_PAGE));
  }
  page.actions = actionsOf(drawing, where, resource, memberAt(own, "actions"));
  addParts(drawing, where, memberAt(own, "parts"), page);
  addItemLists(drawing, where, memberAt(own, "lists"), page);
  return page;
};

/** The properties that the list shows: those the differences name, else all but the id. */
const listOf = (drawing: Drawing, where: string, resource: Resource, own: Json | undefined): Json[] => {
  const list: Json[] = [];
  for (const { text, value } of visitedValuesOf(memberAt(own, "list"))) {
    if (!resource.properties.has(text)) {
      drawing.problems.push(`${where}: list: the contract has no property '${text}'`);
    }
    list.push(value);
  }
  return list.length > 0 ? list : [...resource.properties.keys()].filter((name) => name !== "id");
};

/** A field per parameter of the list but those of paging. A parameter named like a property looks like it. */
const searchOf = (drawing: Drawing, where: string, resource: Resource, own: Json | undefined): Json[] =>
  [...resource.parameters]
    .filter(([name]) => !PAGING.includes(name))
    .map(([name, parameter]) => searchFieldOf(drawing, where, resource, own, [name, parameter]));

const searchFieldOf = (
  drawing: Drawing,
  where: string,
  resource: Resource,
  own: Json | undefined,
  [name, parameter]: readonly [string, JsonObject],
): ViewObject => {
  const mayDiffer = resource.properties.has(name);
  const value = mayDiffer ? memberAt(memberAt(own, "fields"), name) : undefined;
  const schema = valueInPlace({ holder: parameter, key: "schema" }) ?? null;
  const shown = fieldOf(drawing, where, name, schema, { value, mayDiffer });
  if (name === SearchParameter.text) {
    shown.label = ownWordOf(drawing, "Search");
  }
  if (name === SearchParameter.sort) {
    shown.label = ownWordOf(drawing, "Sort by");
  }
  addValuesOfSearch(schema, value, shown);
  shown.required = isTrueAt(parameter, "required");
  return shown;
};

import {
  type JsonObject,
  membersOf,
  type Resource,
  SearchParameter,
  searchableOf,
  sortPropertyOf,
  textAt,
} from "@de-braighter/hexagon-core";
import { type ColumnValue, columnOrderOf, columnValueAt, isEqualInColumn } from "./column-order.ts";
import { isOwnedBy } from "./owned.ts";
import type { Page, Query } from "./page.ts";
import { invalidProblemOf } from "./problem.ts";

/** The parameters that say how many items and which ones, not which items match. */
const PAGING: ReadonlySet<string> = new Set([
  SearchParameter.sort,
  SearchParameter.limit,
  SearchParameter.offset,
]);

/** An item matches when it passes every condition. */
type Condition = (item: JsonObject) => boolean;

/**
 * The page of items that a list asks for, as the SQL store answers it: the owner and every parameter other than paging is a
 * condition, the sort property orders, and the id has the last word, so that pages never overlap.
 */
export const listedPageOf = (
  resource: Resource,
  items: readonly JsonObject[],
  { parameters, owner, unseen = [] }: Query,
): Page => {
  const limit = numberAt(parameters, SearchParameter.limit);
  const offset = numberAt(parameters, SearchParameter.offset);
  if ((limit !== undefined && limit < 0) || (offset !== undefined && offset < 0)) {
    throw invalidProblemOf("limit and offset must not be negative");
  }
  const conditions = membersOf(parameters)
    .filter(([name]) => !PAGING.has(name))
    .map(([name]) => conditionOf(resource, parameters, name, unseen));
  const matching = items.filter(
    (item) =>
      (owner === undefined || isOwnedBy(item, owner)) && conditions.every((condition) => condition(item)),
  );
  const ordered = [...matching].sort(orderOf(textOrUndefinedAt(parameters, SearchParameter.sort)));
  const start = offset ?? 0;
  return {
    items: ordered.slice(start, limit === undefined ? undefined : start + limit),
    total: matching.length,
  };
};

const numberAt = (parameters: JsonObject, name: string): number | undefined => {
  const value = parameters[name];
  return typeof value === "number" ? value : undefined;
};

const textOrUndefinedAt = (parameters: JsonObject, name: string): string | undefined =>
  Object.hasOwn(parameters, name) ? textAt(parameters, name) : undefined;

const conditionOf = (
  resource: Resource,
  parameters: JsonObject,
  name: string,
  unseen: readonly string[],
): Condition => {
  if (name === SearchParameter.text) {
    return textConditionOf(
      searchableOf(resource.properties).filter((property) => !unseen.includes(property)),
      textAt(parameters, name),
    );
  }
  if (resource.columns.has(name)) {
    const wanted = columnValueAt(parameters, name);
    return (item) => isEqualInColumn(columnValueAt(item, name), wanted);
  }
  throw new Error(`${resource.path}: no hook has handled the parameter '${name}'`);
};

/** Any text property holds the text, ignoring case: `position(lower(?) in lower(column)) > 0`. */
const textConditionOf =
  (searched: readonly string[], text: string): Condition =>
  (item) =>
    searched.some((property) => {
      const value = item[property];
      return typeof value === "string" && value.toLowerCase().includes(text.toLowerCase());
    });

/** Items without a value come first upwards and last downwards; the id always decides last, upwards. */
const orderOf =
  (sort: string | undefined) =>
  (first: JsonObject, second: JsonObject): number => {
    const bySort = sort === undefined ? 0 : sortOrderOf(sort, first, second);
    return bySort !== 0 ? bySort : columnOrderOf(columnValueAt(first, "id"), columnValueAt(second, "id"));
  };

const sortOrderOf = (sort: string, first: JsonObject, second: JsonObject): number => {
  const property = sortPropertyOf(sort);
  const isDescending = sort.startsWith("-");
  const order = nullsFirstOrderOf(columnValueAt(first, property), columnValueAt(second, property));
  return isDescending ? -order : order;
};

const nullsFirstOrderOf = (first: ColumnValue, second: ColumnValue): number => {
  if (first.value === null || second.value === null) {
    return Number(second.value === null) - Number(first.value === null);
  }
  return columnOrderOf(first, second);
};

import { elementsOf, type Json, memberOf, sizeOf, textAt, textOf } from "./json.ts";
import { SchemaType, typeOf } from "./schema-type.ts";

/**
 * What the query parameters of a list operation mean by default. The names say it all, so the contract needs no
 * extensions: the name of a property filters by its value, q searches every string property, sort orders by a
 * property (descending with a leading minus), and limit and offset page.
 */
export const SearchParameter = { text: "q", sort: "sort", limit: "limit", offset: "offset" } as const;
export type SearchParameter = (typeof SearchParameter)[keyof typeof SearchParameter];

const NAMES: readonly string[] = Object.values(SearchParameter);

/** What is wrong with a parameter if only the default handles it, or undefined. */
export const searchProblemOf = (
  name: string,
  schema: Json | undefined,
  properties: ReadonlyMap<string, Json>,
): string | undefined => {
  const type = textAt(schema, "type");
  const property = properties.get(name);
  if (NAMES.includes(name)) {
    return property === undefined
      ? knownProblemOf(name, type, schema, properties)
      : "is also the name of a property, so its meaning is unclear";
  }
  if (property === undefined) {
    return "is neither a property nor one of q, sort, limit and offset, so it needs a hook";
  }
  return typeOf(property) === type ? undefined : "must have the type of the property";
};

const knownProblemOf = (
  name: string,
  type: string,
  schema: Json | undefined,
  properties: ReadonlyMap<string, Json>,
): string | undefined => {
  if (name === SearchParameter.text) {
    if (type !== SchemaType.string) {
      return "must be a string";
    }
    return searchableOf(properties).length === 0 ? "needs a string property to search in" : undefined;
  }
  if (name === SearchParameter.sort) {
    return sortProblemOf(schema, properties);
  }
  return type === SchemaType.integer ? undefined : "must be an integer";
};

const sortProblemOf = (
  schema: Json | undefined,
  properties: ReadonlyMap<string, Json>,
): string | undefined => {
  const values = memberOf(schema, "enum");
  if (sizeOf(values) === 0) {
    return "must list the allowed values as enum";
  }
  const unknown = elementsOf(values).find((value) => !properties.has(sortPropertyOf(textOf(value))));
  return unknown === undefined ? undefined : `allows '${textOf(unknown)}', which is not a property`;
};

/** The property that a value of sort names. */
export const sortPropertyOf = (value: string): string => (value.startsWith("-") ? value.slice(1) : value);

/** The properties that q searches in. */
export const searchableOf = (properties: ReadonlyMap<string, Json>): readonly string[] =>
  [...properties.entries()]
    .filter(([name, property]) => name !== "id" && typeOf(property) === SchemaType.string)
    .map(([name]) => name);

import {
  type Declarations,
  isList,
  isObject,
  type Json,
  membersOf,
  Operations,
  type Resource,
  SearchParameter,
} from "@de-braighter/hexagon-core";
import type { ViewObject } from "./drawing.ts";
import { memberAt } from "./node-text.ts";

const PAGING: readonly string[] = [SearchParameter.limit, SearchParameter.offset];

/** The resource of a path, if the contract offers a list of it. */
export const listedResourceOf = (declarations: Declarations, path: string): Resource | undefined => {
  const resource = declarations.resources.get(path);
  return resource?.http === true && resource.operations.has(Operations.list) ? resource : undefined;
};

/** The values of the search that the list knows; a choice takes only a value that the contract names. */
export const chosenOf = (
  problems: string[],
  where: string,
  resource: Resource,
  own: Json | undefined,
): ViewObject => {
  const chosen: ViewObject = {};
  for (const [name, value] of membersOf(isObject(own) ? own : undefined)) {
    if (typeof value === "string" && isSearch(problems, where, resource, name, value)) {
      // Defined, not set, so that no name such as __proto__ reaches the prototype.
      Object.defineProperty(chosen, name, { value, enumerable: true, writable: true, configurable: true });
    }
  }
  return chosen;
};

const isSearch = (
  problems: string[],
  where: string,
  resource: Resource,
  name: string,
  value: string,
): boolean => {
  if (!knowsSearch(problems, where, resource, name)) {
    return false;
  }
  const values = memberAt(memberAt(resource.parameters.get(name), "schema"), "enum");
  if (!isList(values) || values.includes(value)) {
    return true;
  }
  problems.push(`${where}: ${name} has no value '${value}'`);
  return false;
};

/** Whether the list can be narrowed by this name. Its pages are no search. */
export const knowsSearch = (problems: string[], where: string, resource: Resource, name: string): boolean => {
  const isKnown = !PAGING.includes(name) && resource.parameters.has(name);
  if (!isKnown) {
    problems.push(`${where}: ${resource.path} has no search by ${name}`);
  }
  return isKnown;
};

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
import { hasMember, memberAt } from "./node-text.ts";

const PAGING: readonly string[] = [SearchParameter.limit, SearchParameter.offset];
const ShownKind = { count: "count", list: "list" } as const;
type ShownKind = (typeof ShownKind)[keyof typeof ShownKind];

/** What the start page is drawn from: the declarations, the problems found on the way, and the word for its title. */
export interface StartSource {
  readonly declarations: Declarations;
  /** What stands before the paths of the resources. */
  readonly place: string;
  readonly problems: string[];
  readonly startWord: string;
}

/**
 * Puts the start page of ui.yaml into the view: counts and lists of resources, each narrowed by values of its search.
 * It names only a list that the contract offers, a count only where the contract counts a total, and a search only
 * that the list knows. A member of the wrong form is left out, since the schema of ui.yaml names it already.
 */
export const putStart = (view: ViewObject, differences: Json, source: StartSource): void => {
  const start = memberAt(differences, "start");
  if (!isObject(start)) {
    return;
  }
  const title = memberAt(start, "title");
  const own = memberAt(start, "show");
  const shown = (isList(own) ? own : []).map((entry, at) => shownOf(source, `ui: start: show[${at}]`, entry));
  view.start = {
    title: typeof title === "string" ? title : source.startWord,
    show: shown.filter((entry): entry is ViewObject => entry !== undefined),
  };
};

const shownOf = (source: StartSource, where: string, own: Json): ViewObject | undefined => {
  if (!isObject(own)) {
    return undefined;
  }
  if (hasMember(own, ShownKind.count) === hasMember(own, ShownKind.list)) {
    source.problems.push(`${where}: names either count or list`);
    return undefined;
  }
  const kind: ShownKind = hasMember(own, ShownKind.count) ? ShownKind.count : ShownKind.list;
  const path = memberAt(own, kind);
  if (typeof path !== "string") {
    return undefined;
  }
  const resource = listedResourceOf(source.declarations, path);
  if (resource === undefined) {
    source.problems.push(`${where}: the contract has no list at ${path}`);
    return undefined;
  }
  if (kind === ShownKind.count && !resource.countsTotal) {
    source.problems.push(`${where}: the contract counts no total of ${path}`);
    return undefined;
  }
  const label = memberAt(own, "label");
  const shownPath = source.place + path;
  const entry: ViewObject = typeof label === "string" ? { [kind]: shownPath, label } : { [kind]: shownPath };
  entry.where = chosenOf(source.problems, where, resource, memberAt(own, "where"));
  return entry;
};

const listedResourceOf = (declarations: Declarations, path: string): Resource | undefined => {
  const resource = declarations.resources.get(path);
  return resource?.http === true && resource.operations.has(Operations.list) ? resource : undefined;
};

/** The values of the search that the list knows; a choice takes only a value that the contract names. */
const chosenOf = (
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
  const parameter = PAGING.includes(name) ? undefined : resource.parameters.get(name);
  if (parameter === undefined) {
    problems.push(`${where}: ${resource.path} has no search by ${name}`);
    return false;
  }
  const values = memberAt(memberAt(parameter, "schema"), "enum");
  if (!isList(values) || values.includes(value)) {
    return true;
  }
  problems.push(`${where}: ${name} has no value '${value}'`);
  return false;
};

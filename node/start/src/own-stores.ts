import {
  fileLinksOf,
  historyPathsOf,
  isGrouped,
  type ReadApplication,
  type Resource,
  relatedPathsOf,
  storedResourceOf,
  togethersOf,
  totalledPathsOf,
} from "@de-braighter/hexagon-core";
import type { Store } from "@de-braighter/hexagon-flow";
import type { Code } from "./code.ts";

/** Names a resource of a part: part=path, such as lending.library=/loans. */
const PART_AND_PATH = /^([^=/]+)=(\/.*)$/;

/** The stores that a program gives, by the name of the part and the path of the resource, "" for the outermost file. */
export const storesByPartOf = (
  storesByResource: ReadonlyMap<string, Store> = new Map(),
): ReadonlyMap<string, ReadonlyMap<string, Store>> => {
  const storesByPart = new Map<string, Map<string, Store>>();
  for (const [name, store] of storesByResource) {
    const [, part = "", path = name] = PART_AND_PATH.exec(name) ?? [];
    const stores = storesByPart.get(part) ?? new Map<string, Store>();
    storesByPart.set(part, stores.set(path, store));
  }
  return storesByPart;
};

/** The stores of the modules together with those of the program, whose store counts where both give one. */
export const withStores = (
  code: Code,
  given: ReadonlyMap<string, ReadonlyMap<string, Store>>,
): Code & { readonly storesByPart: ReadonlyMap<string, ReadonlyMap<string, Store>> } => {
  const exported: ReadonlyMap<string, ReadonlyMap<string, Store>> = code.storesByPart ?? new Map();
  const parts = new Set([...exported.keys(), ...given.keys()]);
  const storesByPart = new Map(
    [...parts].map((part) => [part, new Map([...(exported.get(part) ?? []), ...(given.get(part) ?? [])])]),
  );
  return { ...code, storesByPart };
};

/** The store that a module or the program gives for a resource, or undefined where the start keeps its items. */
export const ownStoreOf = (code: Code, part: string, resource: Resource): Store | undefined =>
  code.storesByPart?.get(part)?.get(resource.path);

/** The resources of a file whose items the start keeps, with what it keeps of them. */
export const keptResourcesOf = (application: ReadApplication, code: Code): readonly Resource[] =>
  [...application.declarations.resources.values()]
    .filter((resource) => !isGrouped(resource) && ownStoreOf(code, application.name, resource) === undefined)
    .map(storedResourceOf);

/** Whether the start keeps the items of any resource, so that it has to know where. */
export const keepsItems = (application: ReadApplication, code: Code): boolean =>
  keptResourcesOf(application, code).length > 0 ||
  [...application.parts.values()].some((part) => keepsItems(part, code));

/**
 * What is wrong with the stores that a program gives for the resources of one file. The start keeps a message in the
 * transaction of its change, which a store of the program has no part in, so such a resource has no messages.
 */
export const ownStoreProblemsOf = (application: ReadApplication, code: Code): readonly string[] => {
  const { resources } = application.declarations;
  const known = [...resources.keys()].sort().join(", ");
  return [...(code.storesByPart?.get(application.name)?.keys() ?? [])].flatMap((path) => {
    const resource = resources.get(path);
    if (resource === undefined) {
      return [`stores: there is no resource ${path}, known are [${known}]`];
    }
    const problem =
      ownProblemOf(resource) ?? relatedProblemOf(resources, path) ?? messagesProblemOf(resource);
    return problem === undefined ? [] : [`${path}: a resource with a store of the program cannot ${problem}`];
  });
};

/** What only the store of the start can do for a resource. */
const ownProblemOf = (resource: Resource): string | undefined => {
  if (resource.numbers.size > 0) {
    return "have consecutive numbers";
  }
  if (resource.own !== undefined) {
    return "know whose its items are";
  }
  if (resource.seen.size > 0) {
    return "keep properties from some persons";
  }
  if ([...resource.actions.values()].some(({ due }) => due !== undefined)) {
    return "have actions that are due by themselves";
  }
  return togethersOf(resource).length > 0 ? "do an action with several items" : undefined;
};

/** What only stores that share a database can do. */
const relatedProblemOf = (resources: ReadonlyMap<string, Resource>, path: string): string | undefined => {
  if (historyPathsOf(resources).has(path)) {
    return "have a history, nor be one";
  }
  if (fileLinksOf(resources).some(({ from, to }) => from === path || to === path)) {
    return "have files, nor be some";
  }
  if (relatedPathsOf(resources).has(path)) {
    return "refer to others, nor they to it";
  }
  return totalledPathsOf(resources).has(path) ? "have totals or groups, nor can they ask it" : undefined;
};

const messagesProblemOf = ({ send, receive }: Resource): string | undefined =>
  send.size + receive.size > 0 ? "send or receive messages" : undefined;

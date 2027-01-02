import { isGrouped } from "./groups.ts";
import { historyPathsOf } from "./history.ts";
import { fileLinksOf } from "./item-files.ts";
import { DefaultPart, type Resource } from "./resource.ts";
import { togethersOf } from "./resource-calls.ts";
import { SchemaType, typeOf } from "./schema-type.ts";

/** A property that holds the id of an item of a resource. */
export interface ItemReference {
  /** The path of the resource whose items have the property. */
  readonly from: string;
  readonly property: string;
  /** The path of the resource whose items it names. */
  readonly to: string;
}

type ResourcesByPath = ReadonlyMap<string, Resource>;

/** Every reference between the resources of one file. */
export const itemReferencesOf = (resources: ResourcesByPath): readonly ItemReference[] =>
  [...resources.values()].flatMap(({ path, references }) =>
    [...references].map(([property, to]) => ({ from: path, property, to })),
  );

/**
 * The paths of the resources whose writes wait for each other: those that name items of one another, and those whose
 * rules ask the items of others, with the ones they ask. Those with a consecutive number wait too, so that none is given twice,
 * and those with an action on several items, so that two of these calls never wait for each other's items. Those with a
 * history wait too, so that each entry tells of the item as the one before has left it, and those with files, so that no
 * file stays without its item.
 */
export const relatedPathsOf = (resources: ResourcesByPath): ReadonlySet<string> =>
  new Set([
    ...itemReferencesOf(resources).flatMap(({ from, to }) => [from, to]),
    ...historyPathsOf(resources),
    ...fileLinksOf(resources).flatMap(({ from, to }) => [from, to]),
    ...[...resources.values()]
      .filter((resource) => resource.numbers.size > 0 || togethersOf(resource).length > 0)
      .map(({ path }) => path),
    ...[...resources.values()].flatMap(({ path, ruleBindings }) =>
      [...ruleBindings.values()].flatMap(({ asks }) => (asks.size === 0 ? [] : [path, ...asks])),
    ),
  ]);

/** What is wrong with the references of a file, once all its resources are read. */
export const referenceProblemsOf = (resources: ResourcesByPath): readonly string[] =>
  itemReferencesOf(resources).flatMap((reference) => {
    const problem = problemOf(resources, reference);
    return problem === undefined ? [] : [`${reference.from}: references: ${problem}`];
  });

const problemOf = (resources: ResourcesByPath, { from, property, to }: ItemReference): string | undefined => {
  const schema = resources.get(from)?.properties.get(property);
  const target = resources.get(to);
  if (schema === undefined) {
    return `the contract has no property '${property}'`;
  }
  if (property === "id") {
    return "'id' names the item itself";
  }
  if (typeOf(schema) !== SchemaType.string) {
    return `'${property}' is no text, so it cannot hold an id`;
  }
  if (target === undefined) {
    return `'${property}' names ${to}, which is no resource of this file`;
  }
  if (isGrouped(target)) {
    return `'${property}' names ${to}, whose items are groups`;
  }
  const other = [resources.get(from), target].find((one) => one?.parts.driven !== DefaultPart.driven);
  return other === undefined
    ? undefined
    : `'${property}' needs the driven adapter '${DefaultPart.driven}' at ${other.path}`;
};

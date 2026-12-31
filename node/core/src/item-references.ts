import { DefaultPart, type Resource } from "./resource.ts";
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
  const other = [resources.get(from), target].find((one) => one?.parts.driven !== DefaultPart.driven);
  return other === undefined
    ? undefined
    : `'${property}' needs the driven adapter '${DefaultPart.driven}' at ${other.path}`;
};

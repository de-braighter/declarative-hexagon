import { itemReferencesOf, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { memoryStoresOf, type Store } from "@de-braighter/hexagon-flow";
import { type OwnTables, sqlStoresOf } from "@de-braighter/hexagon-sql";

/** Gives a resource of one file its store. */
type StoreOf = (resource: Resource) => Store;

/**
 * The stores that the start gives the resources of each file: in the tables of the file, or in memory where it has
 * none. The stores of one file know each other, and no other file's, since each part keeps its data apart.
 */
export const partStoresOf = (
  application: ReadApplication,
  tablesByPart: ReadonlyMap<string, OwnTables> = new Map(),
): ((part: string, resource: Resource) => Store) => {
  const storesByPart = new Map<string, StoreOf>();
  for (const { name, declarations } of filesOf(application)) {
    const { resources } = declarations;
    const references = itemReferencesOf(resources);
    const tables = tablesByPart.get(name);
    storesByPart.set(
      name,
      tables === undefined
        ? memoryStoresOf(references)
        : sqlStoresOf(resources, references, tables.connections),
    );
  }
  return (part, resource) => {
    const storeOf = storesByPart.get(part);
    if (storeOf === undefined) {
      throw new Error(`The application has no part '${part}'`);
    }
    return storeOf(resource);
  };
};

const filesOf = (application: ReadApplication): readonly ReadApplication[] => [
  application,
  ...[...application.parts.values()].flatMap(filesOf),
];

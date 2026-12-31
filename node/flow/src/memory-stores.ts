import { type ItemReference, type Resource, textAt } from "@de-braighter/hexagon-core";
import { memoryStoreOf } from "./memory-store.ts";
import { type Table, tableOf } from "./memory-table.ts";
import { type Neighbours, relatedStoreOf } from "./related-store.ts";
import type { Store } from "./store.ts";

/** The stores of the resources of one file in memory, which know each other's items where the file relates them. */
export const memoryStoresOf = (references: readonly ItemReference[]): ((resource: Resource) => Store) => {
  const tablesByPath = new Map<string, Table>();
  const neighbours = neighboursIn(tablesByPath);
  return (resource) => {
    const table = tableOf(resource);
    tablesByPath.set(resource.path, table);
    return relatedStoreOf(resource, memoryStoreOf(resource, table), references, neighbours);
  };
};

const neighboursIn = (tablesByPath: ReadonlyMap<string, Table>): Neighbours => {
  let last: Promise<unknown> = Promise.resolve();
  return {
    alone: (work) => {
      const mine = last.then(work);
      // The next one waits for the end of this one, whatever comes of it.
      last = mine.catch(() => undefined);
      return mine;
    },
    has: async (path, id) => tablesByPath.get(path)?.rowsById.has(id) === true,
    isNamed: async ({ from, property, to }, id) =>
      [...(tablesByPath.get(from)?.rowsById ?? [])].some(
        ([other, { item }]) =>
          Object.hasOwn(item, property) && textAt(item, property) === id && !(from === to && other === id),
      ),
  };
};

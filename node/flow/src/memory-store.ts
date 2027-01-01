import { type JsonObject, type Resource, textAt, tracksRevision } from "@de-braighter/hexagon-core";
import { dueIdsIn } from "./memory-due.ts";
import { listedPageOf } from "./memory-list.ts";
import { type Row, type Table, tableOf } from "./memory-table.ts";
import { conflictProblemOf } from "./problem.ts";
import type { Snapshot, Store } from "./store.ts";

/**
 * The store that keeps the items of one resource in memory, as the SQL store keeps them in a table of an H2
 * database in memory: one column per property, the id as the key, and a revision per row when the resource needs one.
 */
export const memoryStoreOf = (resource: Resource, table: Table = tableOf(resource)): Store => {
  const keepsRevision = tracksRevision(resource);
  return {
    list: async ({ parameters }) =>
      listedPageOf(resource, [...table.rowsById.values()].map(itemOfRow), parameters),
    findDue: async (question) => dueIdsIn([...table.rowsById.values()].map(itemOfRow), question),
    create: async (item) => {
      table.insert(item);
      return item;
    },
    read: async (id) => {
      const row = table.rowsById.get(id);
      return row === undefined || keepsRevision ? row : { item: row.item };
    },
    update: async (item, condition) => {
      if (table.write(item, condition)) {
        return item;
      }
      const id = textAt(item, "id");
      table.refuse(condition.expected, id);
      if (table.rowsById.has(id)) {
        throw conflictProblemOf("The stored item changed before the write");
      }
      return undefined;
    },
    delete: async (id, expected) => {
      if (!table.remove(id, expected)) {
        table.refuse(expected, id);
      }
    },
    snapshotOf: async (id: string): Promise<Snapshot | undefined> => {
      if (!keepsRevision) {
        throw new Error(`${resource.path}: this store does not track revisions`);
      }
      return table.rowsById.get(id);
    },
  };
};

const itemOfRow = (row: Row): JsonObject => row.item;

import { type JsonObject, type Resource, textAt, tracksRevision } from "@de-braighter/hexagon-core";
import type { IdCall, ItemCall, ListCall } from "./call.ts";
import { listedPageOf } from "./memory-list.ts";
import { type Row, tableOf } from "./memory-table.ts";
import type { Snapshot, Store } from "./part.ts";
import { conflictProblemOf } from "./problem.ts";

/**
 * The driven part that keeps the items of one resource in memory, as the SQL store keeps them in a table of an H2
 * database in memory: one column per property, the id as the key, and a revision per row when the resource needs one.
 */
export const memoryStoreOf = (resource: Resource): Store => {
  const table = tableOf(resource);
  const keepsRevision = tracksRevision(resource);
  return {
    list: async (call: ListCall) => {
      call.output = listedPageOf(
        resource,
        [...table.rowsById.values()].map(itemOfRow),
        call.input.parameters,
      );
    },
    create: async (call: ItemCall) => {
      table.insert(call.input);
      call.output = call.input;
    },
    read: async (call: IdCall) => {
      const row = table.rowsById.get(call.input);
      if (row !== undefined) {
        call.output = row.item;
      }
      if (row !== undefined && keepsRevision) {
        call.revision = row.revision;
      }
    },
    update: async (call: ItemCall) => {
      const id = textAt(call.input, "id");
      if (table.write(call)) {
        call.output = call.input;
        return;
      }
      table.refuse(call.expected, id);
      if (table.rowsById.has(id)) {
        throw conflictProblemOf("The stored item changed before the write");
      }
    },
    delete: async (call: IdCall) => {
      if (!table.remove(call.input, call.expected)) {
        table.refuse(call.expected, call.input);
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

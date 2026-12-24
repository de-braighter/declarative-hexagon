import type { Resource } from "@de-braighter/hexagon-core";
import type { Store } from "@de-braighter/hexagon-flow";
import type { Query } from "./connections.ts";
import { read, snapshotOf } from "./reads.ts";
import { list } from "./sql-list.ts";
import { tableOf } from "./table.ts";
import { create, remove, update } from "./writes.ts";

/**
 * The driven part that keeps the items of one resource in its table, as the Java build's SqlStoreDelegate does:
 * one column per property, the id as the key, and a revision per row when the resource needs one.
 */
export const sqlStoreOf = (resource: Resource, query: Query): Store => {
  const table = tableOf(resource, query);
  return {
    list: (call) => list(table, call),
    create: (call) => create(table, call),
    read: (call) => read(table, call),
    update: (call) => update(table, call),
    delete: (call) => remove(table, call),
    snapshotOf: (id) => snapshotOf(table, id),
  };
};

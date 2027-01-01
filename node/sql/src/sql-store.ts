import type { Resource } from "@de-braighter/hexagon-core";
import type { Store } from "@de-braighter/hexagon-flow";
import type { Query } from "./connections.ts";
import { findDue } from "./due-items.ts";
import { read, snapshotOf } from "./reads.ts";
import { list } from "./sql-list.ts";
import { type Table, tableOf } from "./table.ts";
import { create, remove, update } from "./writes.ts";

/**
 * The store that keeps the items of one resource in its table, as the Java build's SqlStoreDelegate does:
 * one column per property, the id as the key, and a revision per row when the resource needs one.
 */
export const sqlStoreOf = (resource: Resource, query: Query): Store => storeOn(tableOf(resource, query));

/** The same over any table. */
export const storeOn = (table: Table): Store => {
  return {
    list: (asked) => list(table, asked),
    create: (item) => create(table, item),
    read: (id) => read(table, id),
    update: (item, condition) => update(table, item, condition),
    delete: (id, expected) => remove(table, id, expected),
    snapshotOf: (id) => snapshotOf(table, id),
    findDue: (question) => findDue(table, question),
  };
};

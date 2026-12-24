import { type JsonObject, type Resource, textAt } from "@de-braighter/hexagon-core";
import type { ItemCall } from "./call.ts";
import { changedProblemOf, notFoundProblemOf } from "./problem.ts";
import { storedItemOf } from "./stored-item.ts";
import { isAccepted, type Tags } from "./tags.ts";
import { isUnchanged } from "./unchanged.ts";

/** One row of the table: the item as stored, and its revision, which changes with every write. */
export interface Row {
  readonly item: JsonObject;
  readonly revision: string;
}

/** The rows of one resource by id, with the writes of SQL: each writes only if its conditions hold. */
export interface Table {
  readonly rowsById: Map<string, Row>;
  insert(item: JsonObject): void;
  /** Whether the row was written: it is there, the caller knows its revision, and nothing it built on changed. */
  write(call: ItemCall): boolean;
  /** Whether the row was removed: it is there, and the caller knows its revision. */
  remove(id: string, expected: Tags | undefined): boolean;
  /** Nothing was written. This finds out why, and does not decide anything any more. */
  refuse(expected: Tags | undefined, id: string): void;
}

export const tableOf = (resource: Resource): Table => {
  const rowsById = new Map<string, Row>();
  const rowOf = (item: JsonObject): Row => ({
    item: storedItemOf(resource, item),
    revision: crypto.randomUUID(),
  });
  const isKnown = (expected: Tags | undefined, row: Row): boolean =>
    expected === undefined || isAccepted(expected, row.revision);
  return {
    rowsById,
    insert: (item) => {
      const id = textAt(item, "id");
      if (rowsById.has(id)) {
        // The table's key refuses it, and the SQL store answers such a failure as an error of the server.
        throw new Error(`${resource.path}: an item with id ${id} is already stored`);
      }
      rowsById.set(id, rowOf(item));
    },
    write: (call) => {
      const id = textAt(call.input, "id");
      const row = rowsById.get(id);
      const isWritable =
        row !== undefined &&
        isKnown(call.expected, row) &&
        (call.unchanged === undefined || isUnchanged(row.item, call.unchanged));
      if (isWritable) {
        rowsById.set(id, rowOf(call.input));
      }
      return isWritable;
    },
    remove: (id, expected) => {
      const row = rowsById.get(id);
      return row !== undefined && isKnown(expected, row) && rowsById.delete(id);
    },
    refuse: (expected, id) => {
      if (expected === undefined) {
        return;
      }
      const now = rowsById.get(id);
      if (now === undefined) {
        throw notFoundProblemOf(id);
      }
      if (!isAccepted(expected, now.revision)) {
        throw changedProblemOf();
      }
    },
  };
};

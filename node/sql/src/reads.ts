import { type JsonObject, REVISION_COLUMN } from "@de-braighter/hexagon-core";
import {
  changedProblemOf,
  type IdCall,
  isAccepted,
  notFoundProblemOf,
  type Snapshot,
  type Tags,
} from "@de-braighter/hexagon-flow";
import type { Table } from "./table.ts";
import { itemOfRow } from "./values.ts";

export const foundOf = async (table: Table, id: string): Promise<JsonObject | undefined> =>
  table.itemsOf(await table.query(`select * from ${table.name} where ${table.idColumn} = $1`, [id]))[0];

export const snapshotOf = async (table: Table, id: string): Promise<Snapshot | undefined> => {
  if (!table.keepsRevision) {
    throw new Error("This store does not track revisions");
  }
  const [row] = await table.query(`select * from ${table.name} where ${table.idColumn} = $1`, [id]);
  return row === undefined
    ? undefined
    : { item: itemOfRow(table.resource, row), revision: String(row[REVISION_COLUMN]) };
};

export const read = async (table: Table, call: IdCall): Promise<void> => {
  if (!table.keepsRevision) {
    const found = await foundOf(table, call.input);
    if (found !== undefined) {
      call.output = found;
    }
    return;
  }
  const found = await snapshotOf(table, call.input);
  if (found !== undefined) {
    call.output = found.item;
    call.revision = found.revision;
  }
};

/** Nothing was written. This finds out why, and does not decide anything any more. */
export const refuse = async (table: Table, expected: Tags | undefined, id: string): Promise<void> => {
  if (expected === undefined) {
    return;
  }
  const now = await snapshotOf(table, id);
  if (now === undefined) {
    throw notFoundProblemOf(id);
  }
  if (!isAccepted(expected, now.revision)) {
    throw changedProblemOf();
  }
};

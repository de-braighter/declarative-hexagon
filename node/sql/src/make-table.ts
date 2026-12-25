import type { Resource } from "@de-braighter/hexagon-core";
import { idColumnOf } from "./change-state.ts";
import type { Query } from "./connections.ts";
import { columnTypeOf, quotedOf } from "./dialect.ts";
import { tableColumnsOf } from "./fingerprint.ts";
import type { MadeColumn } from "./record.ts";

/** Makes a table with the columns that the contract asks for, and answers them as the record keeps them. */
export const makeTable = async (
  query: Query,
  resources: readonly Resource[],
  table: string,
): Promise<Map<string, MadeColumn>> => {
  const columns = tableColumnsOf(resources, table);
  const definitions = [...columns].map(([column, type]) => `${quotedOf(column)} ${columnTypeOf(type)}`);
  await query(
    `create table if not exists ${quotedOf(table)} (${definitions.join(", ")}, primary key (${quotedOf(idColumnOf(resources, table))}))`,
  );
  return new Map([...columns].map(([column, type]) => [column, { type, isServed: true }]));
};

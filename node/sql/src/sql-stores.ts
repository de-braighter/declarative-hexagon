import type { ItemReference, Resource } from "@de-braighter/hexagon-core";
import { type Neighbours, relatedStoreOf, type Store } from "@de-braighter/hexagon-flow";
import type { Connections } from "./connections.ts";
import { sqlStoreOf } from "./sql-store.ts";
import { columnOf, type Table, tableOf } from "./table.ts";

/** The lock of every write of related resources, as the Java build takes it, beside the two of a start. */
const RELATED = "1751480425, hashtext(current_schema())";

/** The stores of the resources of one file in their tables, which know each other's items where the file relates them. */
export const sqlStoresOf = (
  resources: ReadonlyMap<string, Resource>,
  references: readonly ItemReference[],
  connections: Connections,
): ((resource: Resource) => Store) => {
  const neighbours = neighboursOf(resources, connections);
  return (resource) =>
    relatedStoreOf(resource, sqlStoreOf(resource, connections.query), references, neighbours);
};

const neighboursOf = (
  resources: ReadonlyMap<string, Resource>,
  { query, transactions }: Connections,
): Neighbours => {
  const tableAt = (path: string): Table => {
    const resource = resources.get(path);
    if (resource === undefined) {
      // The declarations have refused a reference to a resource that is not in the file.
      throw new Error(`${path}: there is no resource to refer to`);
    }
    return tableOf(resource, query);
  };
  return {
    alone: (work) =>
      transactions.transact(async () => {
        await query(`select pg_advisory_xact_lock(${RELATED})`);
        return work();
      }),
    has: async (path, id) => {
      const table = tableAt(path);
      return (await table.query(`select 1 from ${table.name} where ${table.idColumn} = $1`, [id])).length > 0;
    },
    isNamed: async ({ from, property, to }, id) => {
      const table = tableAt(from);
      const others = from === to ? ` and ${table.idColumn} <> $1` : "";
      const sql = `select 1 from ${table.name} where ${columnOf(table, property).name} = $1${others} limit 1`;
      return (await table.query(sql, [id])).length > 0;
    },
  };
};

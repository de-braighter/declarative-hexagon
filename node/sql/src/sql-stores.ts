import {
  historiesOf,
  itemReferencesOf,
  type Resource,
  relatedPathsOf,
  storedResourceOf,
} from "@de-braighter/hexagon-core";
import { type Neighbours, relatedStoreOf, type Store, totalledStoreOf } from "@de-braighter/hexagon-flow";
import type { Connections, Query } from "./connections.ts";
import { groupedTableOf } from "./grouped-table.ts";
import { sqlNumbersOf } from "./number-table.ts";
import { answerFrom } from "./sql-answers.ts";
import { sqlStoreOf, storeOn } from "./sql-store.ts";
import { columnOf, type Table, tableOf } from "./table.ts";
import { create } from "./writes.ts";

/** The lock of every write of related resources, as the Java build takes it, beside the two of a start. */
const RELATED = "1751480425, hashtext(current_schema())";

/** The stores of the resources of one file in their tables, which know each other's items where the file relates them. */
export const sqlStoresOf = (
  resources: ReadonlyMap<string, Resource>,
  connections: Connections,
): ((resource: Resource) => Store) => {
  const references = itemReferencesOf(resources);
  const relatedPaths = relatedPathsOf(resources);
  const tableAt = tablesAt(resources, connections.query);
  const neighbours = neighboursOf(tableAt, connections);
  return (resource) => {
    const { groups } = resource;
    if (groups !== undefined) {
      return storeOn(groupedTableOf(resource, groups, tableAt(groups.of), connections.query));
    }
    const store = sqlStoreOf(storedResourceOf(resource), connections.query);
    const isRelated = relatedPaths.has(resource.path);
    const related = relatedStoreOf(
      resource,
      store,
      references,
      historiesOf(resources, resource.path),
      neighbours,
      isRelated,
    );
    return totalledStoreOf(resource, related, neighbours.ask);
  };
};

type TableAt = (path: string) => Table;

const tablesAt =
  (resources: ReadonlyMap<string, Resource>, query: Query): TableAt =>
  (path) => {
    const resource = resources.get(path);
    if (resource === undefined) {
      // The declarations have refused a reference to a resource that is not in the file.
      throw new Error(`${path}: there is no resource to refer to`);
    }
    return tableOf(resource, query);
  };

const neighboursOf = (tableAt: TableAt, { query, transactions }: Connections): Neighbours => {
  const alone: Neighbours["alone"] = (work) =>
    transactions.transact(async () => {
      await query(`select pg_advisory_xact_lock(${RELATED})`);
      return work();
    });
  return {
    alone,
    transact: (_path, work) => alone(work),
    ask: (question) => answerFrom(tableAt(question.of), question),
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
    numbers: sqlNumbersOf(query, tableAt),
    add: async (path, entry) => {
      await create(tableAt(path), entry);
    },
  };
};

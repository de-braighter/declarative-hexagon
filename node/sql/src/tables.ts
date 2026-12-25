import type { Resource } from "@de-braighter/hexagon-core";
import type { Query } from "./connections.ts";
import { columnTypeOf, quotedOf } from "./dialect.ts";
import { checkOf, tableColumnsOf, wantedOf } from "./fingerprint.ts";
import { type Made, type MadeColumn, madeOf, makeRecord, writeMade } from "./record.ts";

/**
 * Brings the tables to what the contract asks for, as the Java build's OwnTables and Change do, inside the open
 * transaction of the start. Answers the record afterwards, or undefined with the problems. This build makes the
 * tables of a new database; a database whose tables must change is refused until it can change them as Java does.
 * @param running the lock that an instance holds while it runs
 */
export const followContract = async (
  query: Query,
  resources: readonly Resource[],
  problems: string[],
  running: string,
): Promise<Made | undefined> => {
  await makeRecord(query);
  const made = await madeOf(query);
  if (isSettled(made, resources)) {
    return made;
  }
  const [lock] = await query(`select pg_try_advisory_xact_lock(${running}) as locked`);
  if (lock?.locked !== true) {
    problems.push(
      "The contract asks something else of the data, and another instance of the application still runs. Stop it first",
    );
    return undefined;
  }
  const [ran] = made.entries;
  if (ran !== undefined) {
    // The Node.js build reads no file of migrations yet, so it lacks every entry that has run (Change.open).
    problems.push(
      `migrations: '${ran[0]}' has run in this database, and the file does not have it. Is this an older version of the application?`,
    );
    return undefined;
  }
  if (made.columnsByTable.size > 0) {
    problems.push(
      "The contract asks something else of the tables than they hold, and the Node.js build cannot change tables yet. Start the Java build on this database once",
    );
    return undefined;
  }
  return begin(query, resources, problems);
};

/** Whether the database is already what the contract asks for (Change.settled, with no entries of migrations). */
const isSettled = (made: Made, resources: readonly Resource[]): boolean =>
  made.columnsByTable.size > 0 &&
  made.entries.length === 0 &&
  [...made.columnsByTable].every(isServingColumnsOf(resources)) &&
  [...wantedOf(resources).keys()].every(isCheckedOf(made, resources));

const isServingColumnsOf =
  (resources: readonly Resource[]) =>
  ([table, columns]: readonly [string, ReadonlyMap<string, MadeColumn>]): boolean =>
    isSameColumns(servedOf(columns), tableColumnsOf(resources, table));

const isCheckedOf =
  (made: Made, resources: readonly Resource[]) =>
  (table: string): boolean =>
    checkOf(resources, table) === made.checkedByTable.get(table);

const servedOf = (columns: ReadonlyMap<string, MadeColumn>): ReadonlyMap<string, string> =>
  new Map([...columns].filter(([, column]) => column.isServed).map(([name, column]) => [name, column.type]));

const isSameColumns = (one: ReadonlyMap<string, string>, other: ReadonlyMap<string, string>): boolean =>
  one.size === other.size && [...one].every(([name, type]) => other.get(name) === type);

/** A new database gets the tables of today, so nothing has happened to its data yet. */
const begin = async (
  query: Query,
  resources: readonly Resource[],
  problems: string[],
): Promise<Made | undefined> => {
  const tables = [...wantedOf(resources).keys()];
  for (const table of tables) {
    if (await isTableThere(query, table)) {
      problems.push(
        `The table '${table}' is there already, and not made by this application. Give the application a database or a schema of its own, or another name for the table in the weave file`,
      );
    }
  }
  if (problems.length > 0) {
    return undefined;
  }
  const columnsByTable = new Map<string, ReadonlyMap<string, MadeColumn>>();
  for (const table of tables) {
    columnsByTable.set(table, await makeTable(query, resources, table));
  }
  const checkedByTable = new Map(tables.map((table) => [table, checkOf(resources, table)] as const));
  await writeMade(query, { columnsByTable, checkedByTable, entries: [] });
  return madeOf(query);
};

const isTableThere = async (query: Query, table: string): Promise<boolean> =>
  (
    await query(
      "select column_name from information_schema.columns where table_schema = current_schema() and table_name = $1",
      [table],
    )
  ).length > 0;

const makeTable = async (
  query: Query,
  resources: readonly Resource[],
  table: string,
): Promise<ReadonlyMap<string, MadeColumn>> => {
  const columns = tableColumnsOf(resources, table);
  const id = resources.find((resource) => resource.table === table)?.columns.get("id") ?? "id";
  const definitions = [...columns].map(([column, type]) => `${quotedOf(column)} ${columnTypeOf(type)}`);
  await query(
    `create table if not exists ${quotedOf(table)} (${definitions.join(", ")}, primary key (${quotedOf(id)}))`,
  );
  return new Map([...columns].map(([column, type]) => [column, { type, isServed: true }]));
};

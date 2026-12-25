import type { Resource } from "@de-braighter/hexagon-core";
import type { Query } from "./connections.ts";
import { columnTypeOf, quotedOf } from "./dialect.ts";
import { checkOf, sha256Of, tableColumnsOf, wantedOf } from "./fingerprint.ts";
import { type Made, type MadeColumn, madeOf, makeRecord, writeMade } from "./record.ts";
import { shapesOf } from "./shapes.ts";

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
  // As Java's Visit, the entries are judged before the lock, which only a start that may change anything takes.
  if (made.entries.length > 0) {
    problems.push(...extraEntryProblemsOf(made));
    return undefined;
  }
  const [lock] = await query(`select pg_try_advisory_xact_lock(${running}) as locked`);
  if (lock?.locked !== true) {
    problems.push(
      "The contract asks something else of the data, and another instance of the application still runs. Stop it first",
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
  made.wordsByPosition.size === 0 &&
  isSameShapes(made.shapesByPlace, shapesOf(resources)) &&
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

const isSameShapes = (one: ReadonlyMap<string, string>, other: ReadonlyMap<string, string>): boolean =>
  one.size === other.size && [...one].every(([place, shape]) => other.get(place) === shape);

/**
 * The Node.js build reads no file of migrations yet, so it lacks every entry that has run, as an older version does.
 * Where Java's Visit cannot read the words of an entry, both builds answer alike; where it could start, this build
 * cannot judge it yet (#107).
 */
const extraEntryProblemsOf = (made: Made): readonly string[] =>
  made.entries.map(([name, fingerprint], position) => {
    const reason = canReadWordsAt(made, position, fingerprint)
      ? "The Node.js build cannot start beside entries that it lacks yet"
      : "This version cannot read its words";
    return `migrations: '${name}' has run in this database, and this version does not have it. ${reason}. Start a version that has it`;
  });

const canReadWordsAt = (made: Made, position: number, fingerprint: string): boolean => {
  const recorded = made.wordsByPosition.get(position);
  return recorded !== undefined && sha256Of(recorded.words) === fingerprint;
};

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
  const made = {
    columnsByTable,
    checkedByTable,
    entries: [],
    wordsByPosition: new Map(),
    shapesByPlace: shapesOf(resources),
  };
  await writeMade(query, made);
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

import { REVISION_COLUMN } from "@de-braighter/hexagon-core";
import { followColumn, returns } from "./change-column.ts";
import { type ChangeState, idColumnOf, isServing, sortedKeysOf } from "./change-state.ts";
import { tableColumnsOf } from "./fingerprint.ts";
import { makeTable } from "./make-table.ts";
import { lastNameOf, placeOf } from "./migration-place.ts";
import type { MadeColumn } from "./record.ts";

/** What needs no word, and what needs one but has none, as the Java build's Change.follow judges it. */
export const follow = async (change: ChangeState): Promise<void> => {
  const { made, statements, wanted } = change;
  const gone = await goneTablesOf(change);
  const fresh = await freshTablesOf(change);
  if (isAmbiguous(change, "table", gone, fresh)) {
    return;
  }
  for (const table of fresh) {
    if (!made.columnsByTable.has(table)) {
      made.columnsByTable.set(table, await makeTable(statements.query, change.resources, table));
    }
  }
  for (const table of sortedKeysOf(made.columnsByTable)) {
    const columns = made.columnsByTable.get(table) ?? new Map<string, MadeColumn>();
    if (wanted.has(table)) {
      await followColumns(change, table, columns);
    } else if (isServing(made, table)) {
      change.says(`The contract no longer knows the table '${table}'. Its data stays in the database`);
      made.columnsByTable.set(
        table,
        withServedOf(columns, () => false),
      );
    }
  }
};

/** The tables that the contract no longer knows and that hold data nobody kept. */
const goneTablesOf = async (change: ChangeState): Promise<readonly string[]> => {
  const gone: string[] = [];
  for (const table of sortedKeysOf(change.made.columnsByTable)) {
    const isGiven = !change.wanted.has(table) && isServing(change.made, table) && !change.kept.has(table);
    if (isGiven && (await change.statements.rowsOf(table)) > 0) {
      gone.push(table);
    }
  }
  return gone;
};

/** The tables that the contract asks for and the database lacks or holds empty; one with data from before is a question. */
const freshTablesOf = async (change: ChangeState): Promise<readonly string[]> => {
  const fresh: string[] = [];
  for (const table of change.wanted.keys()) {
    if (!change.made.columnsByTable.has(table)) {
      fresh.push(table);
    } else if (!isServing(change.made, table)) {
      const rows = await change.statements.rowsOf(table);
      if (rows === 0) {
        fresh.push(table);
      } else {
        returns(change, placeOf(table), rows);
      }
    }
  }
  return fresh;
};

const withServedOf = (
  columns: ReadonlyMap<string, MadeColumn>,
  isServed: (name: string) => boolean,
): Map<string, MadeColumn> =>
  new Map([...columns].map(([name, { type }]) => [name, { type, isServed: isServed(name) }]));

const followColumns = async (
  change: ChangeState,
  table: string,
  columns: Map<string, MadeColumn>,
): Promise<void> => {
  const { statements } = change;
  const now = tableColumnsOf(change.resources, table);
  const gone: string[] = [];
  for (const name of sortedKeysOf(columns)) {
    if (now.has(name) || columns.get(name)?.isServed !== true || name === REVISION_COLUMN) {
      continue;
    }
    const rows = await statements.rowsOf(table, name);
    if (rows > 0 && !change.kept.has(`${table}.${name}`)) {
      gone.push(`${table}.${name}`);
    }
    if (rows > 0) {
      change.says(`The contract no longer knows the column ${table}.${name}. Its data stays in the database`);
    }
  }
  const fresh = await freshColumnsOf(change, table, columns, now);
  if (isAmbiguous(change, "column", gone, fresh) || !(await isKeyFollowed(change, table))) {
    return;
  }
  for (const [name, type] of now) {
    await followColumn(change, { table, column: name }, type, columns);
  }
  change.made.columnsByTable.set(
    table,
    withServedOf(columns, (name) => now.has(name)),
  );
};

const freshColumnsOf = async (
  change: ChangeState,
  table: string,
  columns: ReadonlyMap<string, MadeColumn>,
  now: ReadonlyMap<string, string>,
): Promise<readonly string[]> => {
  const fresh: string[] = [];
  for (const name of now.keys()) {
    if (name === REVISION_COLUMN) {
      continue;
    }
    const column = columns.get(name);
    const isEmpty =
      column === undefined || (!column.isServed && (await change.statements.rowsOf(table, name)) === 0);
    if (isEmpty) {
      fresh.push(`${table}.${name}`);
    }
  }
  return fresh;
};

/** Whether the ids stand where the contract looks for them; an empty table is made again. */
const isKeyFollowed = async (change: ChangeState, table: string): Promise<boolean> => {
  const { statements, made } = change;
  const id = idColumnOf(change.resources, table);
  const key = await statements.keyOf(table);
  if (key === id) {
    return true;
  }
  if ((await statements.rowsOf(table)) === 0) {
    await statements.drop(table);
    made.columnsByTable.set(table, await makeTable(statements.query, change.resources, table));
  } else {
    change.problems.push(
      `The ids of the table '${table}' stand in the column ${key}, and the contract looks for them in ${id}. Write a rename into the migrations: { rename: { ${table}.${key}: ${id} } }`,
    );
  }
  return false;
};

const isAmbiguous = (
  change: ChangeState,
  what: string,
  gone: readonly string[],
  fresh: readonly string[],
): boolean => {
  const [firstGone] = gone;
  const [firstFresh] = fresh;
  if (firstGone === undefined || firstFresh === undefined) {
    return false;
  }
  change.problems.push(
    `The contract no longer knows the ${what} ${gone.join(", ")}, which holds data, and asks for ${fresh.join(", ")}. Write into the migrations whether this is a rename: { rename: { ${firstGone}: ${lastNameOf(placeOf(firstFresh))} } } or { keep: [${gone.join(", ")}] }`,
  );
  return true;
};

import { isHeld } from "./change-held.ts";
import { type ChangeState, isServing, sortedKeysOf } from "./change-state.ts";
import { sha256Of } from "./fingerprint.ts";
import type { Entry } from "./migrations-file.ts";
import type { MadeColumn } from "./record.ts";

/** An empty place is not in the way of a new name. A version that this database has never seen may have given it up. */
export const renameTables = async (change: ChangeState, entry: Entry): Promise<void> => {
  const { statements, made } = change;
  const namesByOld = new Map<string, string>();
  for (const [place, name] of entry.rename) {
    if (place.column === undefined && isHeld(change, place)) {
      namesByOld.set(place.table, name);
    }
  }
  for (const name of namesByOld.values()) {
    if (made.columnsByTable.has(name) && !namesByOld.has(name) && (await statements.rowsOf(name)) === 0) {
      await statements.drop(name);
      made.columnsByTable.delete(name);
    }
  }
  if (isTaken(change, namesByOld, new Set(made.columnsByTable.keys()), "table ")) {
    return;
  }
  await moveTables(change, namesByOld);
};

/** Every table goes by way of another name, so that two may change places, and its record and marks go with it. */
const moveTables = async (change: ChangeState, namesByOld: ReadonlyMap<string, string>): Promise<void> => {
  const { statements, made } = change;
  for (const old of namesByOld.keys()) {
    await statements.renameTable(old, passingOf(old));
  }
  const moved = new Map<string, Map<string, MadeColumn>>();
  const marked = new Set<string>();
  for (const [old, name] of namesByOld) {
    await statements.renameTable(passingOf(old), name);
    // Who names what the contract no longer knew wants it back.
    if (!isServing(made, old)) {
      change.kept.add(name);
    }
    moved.set(name, made.columnsByTable.get(old) ?? new Map());
    made.columnsByTable.delete(old);
    if (change.changed.delete(old)) {
      marked.add(name);
    }
  }
  for (const table of marked) {
    change.changed.add(table); // two tables may have changed places
  }
  for (const [table, columns] of moved) {
    made.columnsByTable.set(table, columns);
  }
};

export const renameColumns = async (change: ChangeState, entry: Entry): Promise<void> => {
  const namesByTable = new Map<string, Map<string, string>>();
  for (const [place, name] of entry.rename) {
    if (place.column !== undefined && isHeld(change, place)) {
      namesByTable.set(place.table, (namesByTable.get(place.table) ?? new Map()).set(place.column, name));
    }
  }
  for (const table of sortedKeysOf(namesByTable)) {
    if (!(await renameColumnsOf(change, table, namesByTable.get(table) ?? new Map()))) {
      return;
    }
  }
};

/** Answers false where a new name is taken. */
const renameColumnsOf = async (
  change: ChangeState,
  table: string,
  namesByOld: ReadonlyMap<string, string>,
): Promise<boolean> => {
  const { statements } = change;
  const columns = change.made.columnsByTable.get(table) ?? new Map<string, MadeColumn>();
  for (const name of namesByOld.values()) {
    if (
      columns.has(name) &&
      !namesByOld.has(name) &&
      name !== (await statements.keyOf(table)) &&
      (await statements.rowsOf(table, name)) === 0
    ) {
      await statements.drop(table, name);
      columns.delete(name);
    }
  }
  if (isTaken(change, namesByOld, new Set(columns.keys()), `column ${table}.`)) {
    return false;
  }
  for (const old of namesByOld.keys()) {
    await statements.renameColumn(table, old, passingOf(old));
  }
  const moved = new Map<string, MadeColumn>();
  for (const [old, name] of namesByOld) {
    await statements.renameColumn(table, passingOf(old), name);
    // Wanted back, if it was gone.
    moved.set(name, { type: columns.get(old)?.type ?? "", isServed: true });
    columns.delete(old);
  }
  for (const [name, column] of moved) {
    columns.set(name, column);
  }
  change.changed.add(table);
  return true;
};

/** Every name goes by way of another one, so that two may change places. */
const passingOf = (name: string): string => `__hexagon_${sha256Of(name).slice(0, PASSING_DIGITS)}`;

const PASSING_DIGITS = 16;

const isTaken = (
  change: ChangeState,
  namesByOld: ReadonlyMap<string, string>,
  there: ReadonlySet<string>,
  what: string,
): boolean => {
  const taken = [...namesByOld.values()].filter((name) => there.has(name) && !namesByOld.has(name));
  for (const name of taken) {
    change.problems.push(
      `migrations: the ${what}${name} is there already. An entry before has to rename or drop it`,
    );
  }
  return taken.length > 0;
};

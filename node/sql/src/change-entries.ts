import { fillPlace } from "./change-fill.ts";
import { isHeld } from "./change-held.ts";
import { renameColumns, renameTables } from "./change-renames.ts";
import { type ChangeState, sortedKeysOf } from "./change-state.ts";
import { type Place, placeTextOf } from "./migration-place.ts";
import type { Entry } from "./migrations-file.ts";

/** What the record keeps of an entry that has run: its name and its fingerprint. */
export const ranOf = (entry: Entry): readonly [string, string] => [entry.name, entry.fingerprint];

export const isSameRan = (
  one: readonly [string, string] | undefined,
  other: readonly [string, string],
): boolean => one !== undefined && one[0] === other[0] && one[1] === other[1];

/** The entries that have not run yet. Those that have must be the beginning of the file, word by word. */
export const openEntriesOf = (change: ChangeState, entries: readonly Entry[]): readonly Entry[] => {
  for (const [position, ran] of change.made.entries.entries()) {
    const entry = entries[position];
    if (entry === undefined) {
      change.problems.push(
        `migrations: '${ran[0]}' has run in this database, and the file does not have it. Is this an older version of the application?`,
      );
      return [];
    }
    if (!isSameRan(ran, ranOf(entry))) {
      change.problems.push(
        `migrations: '${ran[0]}' has run in this database, and the file now has '${entry.name}' or other words in its place. What has run must stay, and a new entry stands at the end`,
      );
      return [];
    }
  }
  return entries.slice(change.made.entries.length);
};

export const findRemovedByHand = async (change: ChangeState): Promise<void> => {
  for (const table of sortedKeysOf(change.made.columnsByTable)) {
    const there = await change.statements.columnsOf(table);
    for (const column of sortedKeysOf(change.made.columnsByTable.get(table) ?? new Map())) {
      if (!there.includes(column)) {
        change.problems.push(
          `The column ${table}.${column} was made by this application, and somebody has removed it`,
        );
      }
    }
  }
};

export const applyEntry = async (change: ChangeState, entry: Entry): Promise<void> => {
  await renameTables(change, entry);
  await renameColumns(change, entry);
  if (change.problems.length > 0) {
    return;
  }
  for (const fill of entry.fill) {
    await fillPlace(change, fill);
  }
  for (const [place, texts] of entry.values) {
    if (
      isHeld(change, place) &&
      (await change.statements.replace(place.table, place.column ?? "", texts)) > 0
    ) {
      change.changed.add(place.table);
    }
  }
  for (const place of entry.drop) {
    await dropPlace(change, place);
  }
  for (const place of entry.keep) {
    change.kept.add(placeTextOf(place));
  }
  change.says(`Migration '${entry.name}' has run`);
};

const dropPlace = async (change: ChangeState, place: Place): Promise<void> => {
  if (!isHeld(change, place)) {
    return;
  }
  await change.statements.drop(place.table, place.column);
  if (place.column === undefined) {
    change.made.columnsByTable.delete(place.table);
    change.changed.delete(place.table);
  } else {
    change.made.columnsByTable.get(place.table)?.delete(place.column);
    change.changed.add(place.table);
  }
};

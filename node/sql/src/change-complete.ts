import { giveDefault } from "./change-column.ts";
import { fillPlace } from "./change-fill.ts";
import { isHeld } from "./change-held.ts";
import type { ChangeState } from "./change-state.ts";
import { placeTextOf } from "./migration-place.ts";
import type { Fill } from "./migration-values.ts";
import type { Entry } from "./migrations-file.ts";

/**
 * Completes what an older version has written since the entries that it did not have (#100): each column gets the
 * value that the fills of those entries promise, where it has none.
 * @returns whether an older version has visited
 */
export const complete = async (change: ChangeState, entries: readonly Entry[]): Promise<boolean> => {
  const foldedByPlace = new Map<string, Fill>();
  let isVisited = false;
  for (const position of [...change.made.wordsByPosition.keys()].sort((one, other) => one - other)) {
    const entry = entries[position];
    if (change.made.wordsByPosition.get(position)?.isVisited !== true || entry === undefined) {
      continue;
    }
    isVisited = true;
    fold(entry, foldedByPlace);
  }
  if (!isVisited) {
    return false;
  }
  for (const fill of foldedByPlace.values()) {
    if (isHeld(change, fill.place)) {
      await fillPlace(change, fill);
    }
  }
  // The older version may have written any table, so every item is read again and every revision renewed.
  for (const table of change.made.columnsByTable.keys()) {
    change.changed.add(table);
  }
  return true;
};

/** The value that a column has after the entry, where an earlier fill gave it one: a later word, or none after a drop. */
const fold = (entry: Entry, foldedByPlace: Map<string, Fill>): void => {
  for (const fill of entry.fill) {
    const place = placeTextOf(fill.place);
    if (!foldedByPlace.has(place)) {
      foldedByPlace.set(place, fill);
    }
  }
  for (const [place, texts] of entry.values) {
    foldValues(foldedByPlace, placeTextOf(place), texts);
  }
  for (const place of entry.drop) {
    for (const [filled, fill] of foldedByPlace) {
      if (filled === placeTextOf(place) || (place.column === undefined && fill.place.table === place.table)) {
        foldedByPlace.delete(filled);
      }
    }
  }
};

const foldValues = (
  foldedByPlace: Map<string, Fill>,
  place: string,
  texts: ReadonlyMap<string, string>,
): void => {
  const folded = foldedByPlace.get(place);
  const now = typeof folded?.value === "string" ? texts.get(folded.value) : undefined;
  if (folded !== undefined && now !== undefined) {
    foldedByPlace.set(place, { ...folded, value: now, shown: now, text: now, bound: now });
  }
};

/** What is required and has a default is never missing in an item, also not in one that an older version wrote. */
export const giveEveryDefault = async (change: ChangeState): Promise<void> => {
  for (const [table, columns] of change.wanted) {
    for (const column of columns.keys()) {
      await giveDefault(change, { table, column });
    }
  }
};

/** Renews the revisions of every changed table that keeps them. */
export const renewChangedRevisions = async (change: ChangeState, revision: string): Promise<void> => {
  for (const table of change.changed) {
    if (change.made.columnsByTable.get(table)?.has(revision) === true) {
      await change.statements.renewRevisions(table, revision);
    }
  }
};

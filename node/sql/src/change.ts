import { REVISION_COLUMN } from "@de-braighter/hexagon-core";
import { complete, giveEveryDefault, renewChangedRevisions } from "./change-complete.ts";
import { applyEntry, findRemovedByHand, openEntriesOf, ranOf } from "./change-entries.ts";
import { follow } from "./change-follow.ts";
import type { ChangeState } from "./change-state.ts";
import { checkOf } from "./fingerprint.ts";
import { makeTable } from "./make-table.ts";
import type { Entry } from "./migrations-file.ts";
import { writeMade } from "./record.ts";
import { checkRows } from "./row-check.ts";
import { shapesOf } from "./shapes.ts";

/**
 * Brings the tables from what the last start has made to what the contract asks for now, as the Java build's
 * Change.run does: first the entries of the migrations run, then comes what needs no word. What nobody can know is
 * a problem, and then nothing is written.
 */
export const runChange = async (change: ChangeState, entries: readonly Entry[]): Promise<void> => {
  if (change.made.columnsByTable.size === 0) {
    await begin(change);
  } else {
    await changeTables(change, entries);
  }
  if (change.problems.length > 0) {
    return;
  }
  const { made } = change;
  for (const table of change.wanted.keys()) {
    made.checkedByTable.set(table, checkOf(change.resources, table));
  }
  made.entries.splice(0, made.entries.length, ...entries.map(ranOf));
  setShapes(change);
  setWords(change, entries);
  await writeMade(change.statements.query, made);
};

const changeTables = async (change: ChangeState, entries: readonly Entry[]): Promise<void> => {
  const open = openEntriesOf(change, entries);
  await findRemovedByHand(change);
  if (change.problems.length > 0) {
    return;
  }
  const completes = await complete(change, entries);
  for (const entry of change.problems.length > 0 ? [] : open) {
    await applyEntry(change, entry);
    if (change.problems.length > 0) {
      return;
    }
  }
  if (change.problems.length === 0) {
    await follow(change);
  }
  if (change.problems.length > 0) {
    return;
  }
  if (completes) {
    await giveEveryDefault(change);
  }
  await renewChangedRevisions(change, REVISION_COLUMN);
  for (const resource of change.resources) {
    const isKnown =
      checkOf(change.resources, resource.table) === change.made.checkedByTable.get(resource.table);
    if (!isKnown || change.changed.has(resource.table)) {
      await checkRows(change, resource);
    }
  }
};

/**
 * Completes, in a start that is itself a visit, what an even older version wrote since the entries that this version
 * has: as runChange does, but it changes no table, and the entries beyond its file stay as they are.
 */
export const completeVisits = async (change: ChangeState, entries: readonly Entry[]): Promise<void> => {
  if (!(await complete(change, entries)) || change.problems.length > 0) {
    return;
  }
  await giveEveryDefault(change);
  await renewChangedRevisions(change, REVISION_COLUMN);
  for (const [position, entry] of entries.entries()) {
    change.made.wordsByPosition.set(position, {
      fingerprint: entry.fingerprint,
      words: entry.words,
      isVisited: false,
    });
  }
  await writeMade(change.statements.query, change.made);
};

/** Reads every item once, as after a change of the contract. */
export const checkEveryRow = async (change: ChangeState): Promise<void> => {
  for (const resource of change.resources) {
    await checkRows(change, resource);
  }
};

/** A new database gets the tables of today, so nothing has happened to its data yet. */
const begin = async (change: ChangeState): Promise<void> => {
  for (const table of change.wanted.keys()) {
    if ((await change.statements.columnsOf(table)).length > 0) {
      change.problems.push(
        `The table '${table}' is there already, and not made by this application. Give the application a database or a schema of its own, or another name for the table in the weave file`,
      );
    }
  }
  if (change.problems.length > 0) {
    return;
  }
  for (const table of change.wanted.keys()) {
    change.made.columnsByTable.set(table, await makeTable(change.statements.query, change.resources, table));
  }
};

const setShapes = (change: ChangeState): void => {
  change.made.shapesByPlace.clear();
  for (const [place, shape] of shapesOf(change.resources)) {
    change.made.shapesByPlace.set(place, shape);
  }
};

const setWords = (change: ChangeState, entries: readonly Entry[]): void => {
  change.made.wordsByPosition.clear();
  for (const [position, entry] of entries.entries()) {
    change.made.wordsByPosition.set(position, {
      fingerprint: entry.fingerprint,
      words: entry.words,
      isVisited: false,
    });
  }
};

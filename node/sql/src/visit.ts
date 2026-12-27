import {
  isObject,
  type Json,
  REVISION_COLUMN,
  type Resource,
  tracksRevision,
} from "@de-braighter/hexagon-core";
import { judgeOfSchema } from "@de-braighter/hexagon-schemas";
import { isSameRan, ranOf } from "./change-entries.ts";
import { type ChangeState, idColumnOf } from "./change-state.ts";
import { type Place, placeTextOf } from "./migration-place.ts";
import type { Fill } from "./migration-values.ts";
import { type Entry, recordedEntryOf } from "./migrations-file.ts";
import { type Made, writeMade } from "./record.ts";
import { shapesOf } from "./shapes.ts";

/**
 * A start of an older version on a database in which entries have run that its file does not have (#100), as the
 * Java build's Visit judges it. It changes no table: it only judges whether every entry it lacks leaves its data
 * readable and writable for it, and marks them, so that the next start of a newer version completes what it writes.
 */

/** Whether the file is the beginning of what has run, and shorter. */
export const isVisit = (made: Made, entries: readonly Entry[]): boolean =>
  made.columnsByTable.size > 0 &&
  made.entries.length > entries.length &&
  entries.every((entry, position) => isSameRan(made.entries[position], ranOf(entry)));

/** The positions of the entries that have run beyond the end of the file. */
const extraOf = (made: Made, entries: readonly Entry[]): readonly number[] =>
  made.entries.slice(entries.length).map((_, offset) => entries.length + offset);

export const isMarked = (made: Made, entries: readonly Entry[]): boolean =>
  extraOf(made, entries).every((position) => made.wordsByPosition.get(position)?.isVisited === true);

/** Whether an even older version has marked entries that this version has, which it then completes first. */
export const isCompletingOwn = (made: Made, entries: readonly Entry[]): boolean => {
  const extra = new Set(extraOf(made, entries));
  return [...made.wordsByPosition].some(([position, words]) => words.isVisited && !extra.has(position));
};

/** Every reason why this version cannot start here: first those of the entries in their order, then those of the tables. */
export const visitProblemsOf = async (
  change: ChangeState,
  entries: readonly Entry[],
): Promise<readonly string[]> => {
  const problems: string[] = [];
  for (const position of extraOf(change.made, entries)) {
    const reason = reasonAt(change, position);
    if (reason !== undefined) {
      problems.push(
        `migrations: '${change.made.entries[position]?.[0]}' has run in this database, and this version does not have it. ${reason}. Start a version that has it`,
      );
    }
  }
  for (const [table, columns] of change.wanted) {
    await fitsTable(change, table, columns, problems);
  }
  return problems;
};

/** Marks the entries that this version does not have, which is all a visit writes, and answers what it says. */
export const markVisit = async (change: ChangeState, entries: readonly Entry[]): Promise<string> => {
  const extra = extraOf(change.made, entries);
  for (const position of extra) {
    const words = change.made.wordsByPosition.get(position);
    if (words !== undefined) {
      change.made.wordsByPosition.set(position, { ...words, isVisited: true });
    }
  }
  await writeMade(change.statements.query, change.made);
  const names = extra.map((position) => `'${change.made.entries[position]?.[0]}'`);
  return `This version does not have the migrations ${names.join(", ")}. What it writes, the next start of a version with them completes`;
};

/** Every reason why the entry at the position closes the way back, joined, or undefined when it leaves it open. */
const reasonAt = (change: ChangeState, position: number): string | undefined => {
  const [name = "", fingerprint = ""] = change.made.entries[position] ?? [];
  const entry = recordedEntryOf(name, fingerprint, change.made.wordsByPosition.get(position)?.words);
  if (entry === undefined) {
    return "This version cannot read its words";
  }
  const reasons = [
    ...entry.rename.map(([place]) => `It renames ${placeTextOf(place)}`),
    ...entry.fill
      .filter((fill) => isKnown(change, fill.place) && !isTaken(change.resources, fill))
      .map(refusedFillTextOf),
    ...entry.values
      .filter(([place]) => isKnown(change, place))
      .map(([place]) => `It replaces the values of ${placeTextOf(place)}`),
    ...entry.drop.filter((place) => isKnown(change, place)).map((place) => `It drops ${placeTextOf(place)}`),
  ];
  return reasons.length === 0 ? undefined : reasons.join(". ");
};

const refusedFillTextOf = (fill: Fill): string =>
  `It fills ${placeTextOf(fill.place)} with ${fill.shown}, which this version does not take`;

/** Whether the contract of this version has the table, or the column, with the revision of a table that tracks it. */
const isKnown = (change: ChangeState, place: Place): boolean => {
  const columns = change.wanted.get(place.table);
  if (columns === undefined) {
    return false;
  }
  return (
    place.column === undefined ||
    columns.has(place.column) ||
    (place.column === REVISION_COLUMN && isTracking(change.resources, place.table))
  );
};

/** Whether every property of this version that the column holds takes the value, judged as the rows are. */
const isTaken = (resources: readonly Resource[], fill: Fill): boolean =>
  resources.every((resource) => resource.table !== fill.place.table || isTakenByEvery(resource, fill));

const isTakenByEvery = (resource: Resource, fill: Fill): boolean =>
  [...resource.properties].every(
    ([property, schema]) =>
      fill.place.column !== resource.columns.get(property) || isTakenBy(resource, schema, fill.value),
  );

const isTakenBy = (resource: Resource, property: Json, value: Json): boolean => {
  const components = resource.schema.components;
  const schema = {
    ...(isObject(property) ? property : {}),
    ...(components === undefined ? {} : { components }),
  };
  return judgeOfSchema(schema)(value).length === 0;
};

const isTracking = (resources: readonly Resource[], table: string): boolean =>
  resources.some((resource) => resource.table === table && tracksRevision(resource));

const fitsTable = async (
  change: ChangeState,
  table: string,
  columns: ReadonlyMap<string, string>,
  problems: string[],
): Promise<void> => {
  const there = change.made.columnsByTable.get(table);
  if (there === undefined) {
    problems.push(`The table ${table}, which this version needs, is not in the database`);
    return;
  }
  for (const [column, type] of columns) {
    problems.push(...columnMisfitsOf(`${table}.${column}`, type, there.get(column)));
  }
  const revision = there.get(REVISION_COLUMN);
  const isRecorded = revision?.isServed === true;
  if (isTracking(change.resources, table) !== isRecorded) {
    problems.push(
      isRecorded
        ? `The newer version tracks revisions in ${table} and this one does not`
        : `This version tracks revisions in ${table} and the newer one does not`,
    );
  }
  const id = idColumnOf(change.resources, table);
  const key = there.has(id) ? await change.statements.keyOf(table) : id;
  if (key !== id) {
    problems.push(
      `The ids of the table ${table} stand in the column ${key}, and this version looks for them in ${id}`,
    );
  }
  const shapes = shapesOf(change.resources);
  for (const column of columns.keys()) {
    const place = `${table}.${column}`;
    const shape = shapes.get(place);
    if (shape !== undefined && shape !== change.made.shapesByPlace.get(place)) {
      problems.push(
        `The newer version says something else of what is inside ${place}, which this version would rewrite as a whole`,
      );
    }
  }
};

const columnMisfitsOf = (
  place: string,
  type: string,
  column: { readonly type: string; readonly isServed: boolean } | undefined,
): readonly string[] => {
  if (column === undefined) {
    return [`The column ${place}, which this version needs, is not in the database`];
  }
  if (column.type !== type) {
    return [`The column ${place} has the type ${column.type}, and this version needs ${type}`];
  }
  return column.isServed ? [] : [`The newer version no longer serves ${place}, so its data may be old`];
};

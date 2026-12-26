import { type ApplicationFile, type Resource, SchemaType } from "@de-braighter/hexagon-core";
import { beforeOf, type Known, knownTablesOf, NOTHING } from "./migration-known.ts";
import { columnPlaceOf, type Place, placeTextOf } from "./migration-place.ts";
import { isTypeFitting } from "./migration-values.ts";
import { type Entry, migrationsOf } from "./migrations-file.ts";

/** The columns of each table at one time, and the tables of which nobody knows the columns any more. */
interface Then {
  readonly tables: Map<string, Map<string, Known>>;
  readonly anything: Set<string>;
  readonly problems: string[];
}

/**
 * The problems of a file of migrations that show without a database, as the Java build's Migrations.check finds them.
 * It walks from the tables of today back to those of yesterday: what an entry has made must be there when it has
 * run, and must be right today unless a later entry changes it.
 */
export const migrationProblemsOf = (
  file: ApplicationFile | undefined,
  resources: readonly Resource[],
): readonly string[] => {
  const migrations = migrationsOf(file);
  const then: Then = {
    tables: knownTablesOf(resources),
    anything: new Set(),
    problems: [...migrations.problems],
  };
  for (const entry of [...migrations.entries].reverse()) {
    const at = `migrations: ${entry.name}: `;
    beforeKeepAndDrop(entry, then, at);
    beforeValuesAndFill(entry, then, at);
    beforeRename(entry, then, at);
    twice(entry, then, at);
  }
  return then.problems;
};

const beforeKeepAndDrop = (entry: Entry, then: Then, at: string): void => {
  const kept = new Set(entry.keep.map(placeTextOf));
  for (const place of entry.drop.filter((dropped) => kept.has(placeTextOf(dropped)))) {
    then.problems.push(`${at}drops and keeps ${placeTextOf(place)}`);
  }
  for (const place of entry.drop) {
    const known = place.column === undefined ? undefined : then.tables.get(place.table)?.get(place.column);
    if (known?.isNeeded === true) {
      then.problems.push(
        `${at}drops ${placeTextOf(place)}, but the contract requires it, and no later entry fills it`,
      );
    }
  }
  for (const place of [...entry.keep, ...entry.drop]) {
    beforeGone(place, then, at);
  }
};

const beforeGone = (place: Place, then: Then, at: string): void => {
  const columns = then.tables.get(place.table);
  if (place.column === undefined) {
    if (columns === undefined) {
      then.tables.set(place.table, new Map());
      then.anything.add(place.table);
    }
  } else if (columns === undefined) {
    then.problems.push(at + missingOf(place, `table '${place.table}'`));
  } else if (!columns.has(place.column)) {
    columns.set(place.column, NOTHING);
  }
};

const beforeValuesAndFill = (entry: Entry, then: Then, at: string): void => {
  for (const [place, texts] of entry.values) {
    const known = knownAt(then, place, at);
    if (known?.type === undefined) {
      continue;
    }
    if (known.type !== SchemaType.string) {
      then.problems.push(`${at}${placeTextOf(place)} has the type ${known.type}, and values are for texts`);
      continue;
    }
    for (const text of texts.values()) {
      mayStand(known, place, text, then, at);
    }
    then.tables.get(place.table)?.set(place.column ?? "", beforeOf(known, texts.keys()));
  }
  for (const { place, type, shown, text } of entry.fill) {
    const known = knownAt(then, place, at);
    if (known?.type === undefined) {
      continue;
    }
    if (!isTypeFitting(type, known.type)) {
      then.problems.push(
        `${at}${placeTextOf(place)} has the type ${known.type}, and '${shown}' has the type ${type}`,
      );
    } else {
      mayStand(known, place, text, then, at);
    }
    then.tables.get(place.table)?.set(place.column ?? "", { ...known, isNeeded: false });
  }
};

const mayStand = (known: Known, place: Place, text: string, then: Then, at: string): void => {
  if (known.texts !== undefined && !known.texts.has(text)) {
    then.problems.push(
      `${at}the contract does not know '${text}' for ${placeTextOf(place)}, and no later entry replaces it`,
    );
  }
};

const beforeRename = (entry: Entry, then: Then, at: string): void => {
  const columns: (readonly [Place, Known])[] = [];
  const tables = new Map<string, Map<string, Known>>();
  for (const [place, name] of entry.rename) {
    if (place.column !== undefined) {
      const known = knownAt(then, columnPlaceOf(place.table, name), at);
      if (known !== undefined) {
        columns.push([place, known]);
      }
    } else {
      renameTableBack(place, name, then, tables, at);
    }
  }
  moveNamesBack(entry, then, columns, tables);
};

/** All new names go before an old one comes, so that two may change places. */
const moveNamesBack = (
  entry: Entry,
  then: Then,
  columns: readonly (readonly [Place, Known])[],
  tables: ReadonlyMap<string, Map<string, Known>>,
): void => {
  for (const [place, name] of entry.rename) {
    if (place.column !== undefined) {
      then.tables.get(place.table)?.delete(name);
    }
  }
  for (const [place, known] of columns) {
    then.tables.get(place.table)?.set(place.column ?? "", known);
  }
  for (const [place, name] of entry.rename) {
    if (place.column === undefined) {
      then.tables.delete(name);
    }
  }
  for (const [table, known] of tables) {
    then.tables.set(table, known);
  }
};

const renameTableBack = (
  place: Place,
  name: string,
  then: Then,
  tables: Map<string, Map<string, Known>>,
  at: string,
): void => {
  const columns = then.tables.get(name);
  if (columns === undefined) {
    then.problems.push(at + missingOf(place, `table '${name}'`));
    return;
  }
  tables.set(place.table, columns);
  if (then.anything.has(name)) {
    then.anything.add(place.table);
  }
};

/** Two old names cannot become the same new one. */
const twice = (entry: Entry, then: Then, at: string): void => {
  const targets = new Set<string>();
  for (const [place, name] of entry.rename) {
    const target = place.column === undefined ? name : `${place.table}.${name}`;
    if (targets.has(target)) {
      then.problems.push(`${at}two names become ${target}`);
    }
    targets.add(target);
  }
};

/** What is known of a column at this time, or undefined if there is no such column. */
const knownAt = (then: Then, place: Place, at: string): Known | undefined => {
  const columns = then.tables.get(place.table);
  if (columns === undefined) {
    then.problems.push(at + missingOf(place, `table '${place.table}'`));
    return undefined;
  }
  const known = columns.get(place.column ?? "");
  if (known !== undefined) {
    return known;
  }
  if (then.anything.has(place.table)) {
    return NOTHING;
  }
  then.problems.push(at + missingOf(place, `column ${placeTextOf(place)}`));
  return undefined;
};

const missingOf = (place: Place, what: string): string =>
  `${placeTextOf(place)}: there is no ${what} after this entry. If a later version has given it up, an entry has to drop or keep it`;

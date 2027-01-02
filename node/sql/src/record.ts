import type { Query } from "./connections.ts";
import { makeFileTable } from "./file-table.ts";
import { makeMessageTables } from "./message-tables.ts";
import { makeNumberTable } from "./number-table.ts";
import type { Row } from "./values.ts";

/** One column that the application has made: its type of the contract, and whether the contract knew it last. */
export interface MadeColumn {
  readonly type: string;
  readonly isServed: boolean;
}

/** The words of one entry that has run, and whether an older version that lacks it has started since (Made.Words). */
export interface MadeWords {
  readonly fingerprint: string;
  readonly words: string;
  readonly isVisited: boolean;
}

/**
 * What the application has made in its database, as the database itself records it in the tables of the Java
 * build (Made): the columns by table, what the rows of each table were last checked against, the entries of the
 * migrations that have run, as name and fingerprint, their words by position, and the shapes inside the columns
 * of lists and objects by table.column.
 */
export interface Made {
  readonly columnsByTable: ReadonlyMap<string, ReadonlyMap<string, MadeColumn>>;
  readonly checkedByTable: ReadonlyMap<string, string | null>;
  readonly entries: readonly (readonly [string, string])[];
  readonly wordsByPosition: ReadonlyMap<number, MadeWords>;
  readonly shapesByPlace: ReadonlyMap<string, string>;
}

const COLUMNS = '"__hexagon_columns"';
const TABLES = '"__hexagon_tables"';
const ENTRIES = '"__hexagon_migrations"';
const WORDS = '"__hexagon_words"';
const SHAPES = '"__hexagon_shapes"';

export const makeRecord = async (query: Query): Promise<void> => {
  await query(
    `create table if not exists ${COLUMNS} (table_name varchar, column_name varchar, type varchar, served boolean, primary key (table_name, column_name))`,
  );
  await query(`create table if not exists ${TABLES} (table_name varchar primary key, checked varchar)`);
  await query(
    `create table if not exists ${ENTRIES} (position integer primary key, name varchar, fingerprint varchar)`,
  );
  await query(
    `create table if not exists ${WORDS} (position integer primary key, fingerprint varchar, words varchar, visited boolean)`,
  );
  await query(`create table if not exists ${SHAPES} (place varchar primary key, shape varchar)`);
  await makeMessageTables(query);
  await makeNumberTable(query);
  await makeFileTable(query);
};

export const madeOf = async (query: Query): Promise<Made> => {
  const columnsByTable = new Map<string, Map<string, MadeColumn>>();
  for (const row of await query(`select table_name, column_name, type, served from ${COLUMNS}`)) {
    const table = textAt(row, "table_name");
    const columns = columnsByTable.get(table) ?? new Map<string, MadeColumn>();
    columns.set(textAt(row, "column_name"), { type: textAt(row, "type"), isServed: row.served === true });
    columnsByTable.set(table, columns);
  }
  const checkedByTable = new Map<string, string | null>();
  for (const row of await query(`select table_name, checked from ${TABLES}`)) {
    checkedByTable.set(textAt(row, "table_name"), row.checked === null ? null : textAt(row, "checked"));
  }
  const entryOf = (row: Row): readonly [string, string] => [textAt(row, "name"), textAt(row, "fingerprint")];
  const entries = (await query(`select name, fingerprint from ${ENTRIES} order by position`)).map(entryOf);
  const wordsByPosition = new Map<number, MadeWords>();
  for (const row of await query(`select position, fingerprint, words, visited from ${WORDS}`)) {
    const words = {
      fingerprint: textAt(row, "fingerprint"),
      words: textAt(row, "words"),
      isVisited: row.visited === true,
    };
    wordsByPosition.set(Number(row.position), words);
  }
  const shapesByPlace = new Map<string, string>();
  for (const row of await query(`select place, shape from ${SHAPES}`)) {
    shapesByPlace.set(textAt(row, "place"), textAt(row, "shape"));
  }
  return { columnsByTable, checkedByTable, entries, wordsByPosition, shapesByPlace };
};

/** A text of the record. Only this application writes it, so anything else means that somebody changed it by hand. */
const textAt = (row: Row, column: string): string => {
  const value = row[column];
  if (typeof value !== "string") {
    throw new Error(
      `The record of the tables holds no text in ${column}, so somebody has changed it by hand`,
    );
  }
  return value;
};

export const writeMade = async (query: Query, made: Made): Promise<void> => {
  for (const record of [COLUMNS, TABLES, ENTRIES, WORDS, SHAPES]) {
    await query(`delete from ${record}`);
  }
  for (const [table, columns] of made.columnsByTable) {
    for (const [column, { type, isServed }] of columns) {
      await query(`insert into ${COLUMNS} values ($1, $2, $3, $4)`, [table, column, type, isServed]);
    }
    await query(`insert into ${TABLES} values ($1, $2)`, [table, made.checkedByTable.get(table) ?? null]);
  }
  for (const [position, [name, fingerprint]] of made.entries.entries()) {
    await query(`insert into ${ENTRIES} values ($1, $2, $3)`, [position, name, fingerprint]);
  }
  for (const [position, { fingerprint, words, isVisited }] of made.wordsByPosition) {
    await query(`insert into ${WORDS} values ($1, $2, $3, $4)`, [position, fingerprint, words, isVisited]);
  }
  for (const [place, shape] of made.shapesByPlace) {
    await query(`insert into ${SHAPES} values ($1, $2)`, [place, shape]);
  }
};

/** Whether two records say the same, as Made.equals compares them. */
export const isSameMade = (one: Made, other: Made): boolean =>
  JSON.stringify(madeTextOf(one)) === JSON.stringify(madeTextOf(other));

const madeTextOf = (made: Made): unknown => ({
  columns: [...made.columnsByTable]
    .sort(byName)
    .map(([table, columns]) => [table, [...columns].sort(byName)]),
  checked: [...made.checkedByTable].sort(byName),
  entries: made.entries,
  words: [...made.wordsByPosition].sort(([one], [other]) => one - other),
  shapes: [...made.shapesByPlace].sort(byName),
});

const byName = (one: readonly [string, unknown], other: readonly [string, unknown]): number =>
  one[0] < other[0] ? -1 : Number(one[0] > other[0]);

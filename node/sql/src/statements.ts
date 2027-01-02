import { SchemaType } from "@de-braighter/hexagon-core";
import type { Query } from "./connections.ts";
import { columnTypeOf, quotedOf } from "./dialect.ts";
import { forgetFilesOf } from "./file-table.ts";
import type { SqlValue } from "./values.ts";

/** The statements that change the tables, on the connection of the start, as the Java build's Sql writes them. */
export interface Statements {
  readonly query: Query;
  /** The columns that a table has now, or none if there is no such table. */
  columnsOf(table: string): Promise<readonly string[]>;
  /** The column of the primary key, or "" if the table has none. */
  keyOf(table: string): Promise<string>;
  makeColumn(table: string, column: string, type: string): Promise<void>;
  widen(table: string, column: string): Promise<void>;
  renameTable(table: string, to: string): Promise<void>;
  renameColumn(table: string, column: string, to: string): Promise<void>;
  /** Drops the column, or the table where no column is named. */
  drop(table: string, column?: string): Promise<void>;
  /** How many rows the table holds, or how many of them have a value in the column. */
  rowsOf(table: string, column?: string): Promise<number>;
  /**
   * Gives the value to every row without one, and answers how many there were. A number is bound as a decimal, as
   * the Java build binds a BigDecimal, so 5.0 fills a column of whole numbers with 5.
   */
  fill(table: string, column: string, value: SqlValue, isNumber: boolean): Promise<number>;
  /** Replaces each old text by its new one in one statement, so that two texts may change places. */
  replace(table: string, column: string, texts: ReadonlyMap<string, string>): Promise<number>;
  /** Whoever knows a version from before has to look again. */
  renewRevisions(table: string, revision: string): Promise<void>;
}

export const statementsOf = (query: Query): Statements => ({
  query,
  ...readingsOf(query),
  ...changesOf(query),
});

type Readings = Pick<Statements, "columnsOf" | "keyOf" | "rowsOf">;

const readingsOf = (query: Query): Readings => ({
  columnsOf: async (table) =>
    (
      await query(
        "select column_name from information_schema.columns where table_schema = current_schema() and table_name = $1",
        [table],
      )
    ).map((row) => String(row.column_name)),
  keyOf: async (table) => {
    const [row] = await query(KEY, [table]);
    return row === undefined ? "" : String(row.column_name);
  },
  rowsOf: async (table, column) =>
    countOf(
      await query(
        `select count(${column === undefined ? "*" : quotedOf(column)}) as count from ${quotedOf(table)}`,
      ),
    ),
});

const changesOf = (query: Query): Omit<Statements, keyof Readings | "query"> => ({
  makeColumn: async (table, column, type) => {
    await query(`alter table ${quotedOf(table)} add column ${quotedOf(column)} ${columnTypeOf(type)}`);
  },
  widen: async (table, column) => {
    await query(
      `alter table ${quotedOf(table)} alter column ${quotedOf(column)} set data type ${columnTypeOf(SchemaType.number)}`,
    );
  },
  renameTable: async (table, to) => {
    await query(`alter table ${quotedOf(table)} rename to ${quotedOf(to)}`);
  },
  renameColumn: async (table, column, to) => {
    await query(`alter table ${quotedOf(table)} rename column ${quotedOf(column)} to ${quotedOf(to)}`);
  },
  drop: async (table, column) => {
    const keys = column === undefined ? await query(KEY, [table]) : [];
    for (const { column_name: key } of keys) {
      await forgetFilesOf(query, quotedOf(table), quotedOf(String(key)));
    }
    await query(
      column === undefined
        ? `drop table ${quotedOf(table)}`
        : `alter table ${quotedOf(table)} drop column ${quotedOf(column)}`,
    );
  },
  fill: async (table, column, value, isNumber) =>
    countOf(
      await query(
        `with changed as (update ${quotedOf(table)} set ${quotedOf(column)} = $1${isNumber ? "::numeric" : ""} where ${quotedOf(column)} is null returning 1) select count(*) as count from changed`,
        [value],
      ),
    ),
  replace: (table, column, texts) => replace(query, table, column, texts),
  renewRevisions: async (table, revision) => {
    await query(`update ${quotedOf(table)} set ${quotedOf(revision)} = gen_random_uuid()`);
  },
});

/** The column of the primary key of a table of the schema, as pgjdbc's getPrimaryKeys finds it. */
const KEY =
  "select kcu.column_name from information_schema.table_constraints tc join information_schema.key_column_usage kcu" +
  " on kcu.constraint_name = tc.constraint_name and kcu.table_schema = tc.table_schema" +
  " where tc.constraint_type = 'PRIMARY KEY' and tc.table_schema = current_schema() and tc.table_name = $1 order by kcu.ordinal_position";

const replace = async (
  query: Query,
  table: string,
  column: string,
  texts: ReadonlyMap<string, string>,
): Promise<number> => {
  const olds = [...texts.keys()];
  const cases = olds.map(
    (_, position) => ` when $${2 * position + 1} then cast($${2 * position + 2} as varchar)`,
  );
  const marks = olds.map((_, position) => `$${2 * olds.length + position + 1}`);
  const values = [...[...texts].flat(), ...olds];
  const name = quotedOf(column);
  return countOf(
    await query(
      `with changed as (update ${quotedOf(table)} set ${name} = case ${name}${cases.join("")} end where ${name} in (${marks.join(", ")}) returning 1) select count(*) as count from changed`,
      values,
    ),
  );
};

const countOf = (rows: readonly { readonly count?: unknown }[]): number => Number(rows[0]?.count ?? 0);

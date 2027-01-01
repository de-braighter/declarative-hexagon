import { highestNumberOf } from "@de-braighter/hexagon-core";
import type { NumberRow, Numbers } from "@de-braighter/hexagon-flow";
import type { Query } from "./connections.ts";
import { columnOf, type Table } from "./table.ts";

/** The last number of each row of consecutive numbers, which both builds share. */
const NUMBERS = '"__hexagon_numbers"';

export const makeNumberTable = async (query: Query): Promise<void> => {
  await query(`create table if not exists ${NUMBERS} (name varchar primary key, last bigint)`);
};

/** The numbers beside the items, so that a write which fails gives its number back. */
export const sqlNumbersOf = (query: Query, tableAt: (path: string) => Table): Numbers => ({
  lastOf: async (row) => {
    const [kept] = await query(`select last from ${NUMBERS} where name = $1`, [nameOf(row)]);
    return kept === undefined ? highestOf(tableAt(row.resource.path), row) : Number(kept.last);
  },
  keep: async (row, last) => {
    await query(
      `insert into ${NUMBERS} (name, last) values ($1, $2) on conflict (name) do update set last = excluded.last`,
      [nameOf(row), last],
    );
  },
});

const nameOf = ({ resource, property, year }: NumberRow): string =>
  [resource.table, resource.columns.get(property) ?? property, ...(year === undefined ? [] : [year])].join(
    ".",
  );

/** Only the first number of a row looks at the items, which may come from before the application gave numbers. */
const highestOf = async (table: Table, { property, number, year }: NumberRow): Promise<number> => {
  const column = columnOf(table, property).name;
  const rows = await table.query(`select ${column} as shown from ${table.name} where ${column} is not null`);
  return highestNumberOf(
    number,
    rows.map(({ shown }) => String(shown)),
    year,
  );
};

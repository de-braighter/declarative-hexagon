import type { DueQuestion } from "@de-braighter/hexagon-flow";
import { byCodeOf } from "./dialect.ts";
import { boundOf } from "./statement.ts";
import { columnOf, type Table } from "./table.ts";

/** The ids of the items for which an action is due, in the order of the codes of their letters. */
export const findDue = async (table: Table, question: DueQuestion): Promise<readonly string[]> => {
  const { state, states, date, latest, behind, limit } = question;
  const bound = boundOf();
  const id = byCodeOf(table.idColumn);
  const conditions = [
    `${columnOf(table, state).name} in (${states.map((one) => bound.mark(one)).join(", ")})`,
    `${byCodeOf(columnOf(table, date).name)} <= ${bound.mark(latest)}`,
    `${id} > ${bound.mark(behind)}`,
  ].join(" and ");
  const found = `select ${table.idColumn} as id from ${table.name} where ${conditions}`;
  const rows = await table.query(`${found} order by ${id} limit ${limit}`, bound.values);
  return rows.map((row) => String(row.id));
};

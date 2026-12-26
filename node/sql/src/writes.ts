import { type Json, type JsonObject, membersOf, REVISION_COLUMN, textAt } from "@de-braighter/hexagon-core";
import { conflictProblemOf, type IdCall, type ItemCall, type Tags } from "@de-braighter/hexagon-flow";
import { quotedOf } from "./dialect.ts";
import { foundOf, refuse } from "./reads.ts";
import { type Bound, boundOf } from "./statement.ts";
import { columnOf, type Table } from "./table.ts";
import { sqlValueAt } from "./values.ts";

const REVISION = quotedOf(REVISION_COLUMN);

export const create = async (table: Table, call: ItemCall): Promise<void> => {
  const bound = boundOf();
  const names = [...table.columnsByProperty.values()].map((column) => column.name);
  const markOf = (property: string): string => bound.mark(sqlValueAt(call.input, property));
  const marks = [...table.columnsByProperty.keys()].map(markOf);
  if (table.keepsRevision) {
    names.push(REVISION);
    marks.push(bound.mark(crypto.randomUUID()));
  }
  await table.query(
    `insert into ${table.name} (${names.join(", ")}) values (${marks.join(", ")})`,
    bound.values,
  );
  call.output = call.input;
};

export const update = async (table: Table, call: ItemCall): Promise<void> => {
  const id = textAt(call.input, "id");
  const bound = boundOf();
  if ((await table.query(updateOf(table, call, bound), bound.values)).length > 0) {
    call.output = call.input;
    return;
  }
  await refuse(table, call.expected, id);
  if ((await foundOf(table, id)) !== undefined) {
    throw conflictProblemOf("The stored item changed before the write");
  }
};

export const remove = async (table: Table, call: IdCall): Promise<void> => {
  const bound = boundOf([call.input]);
  const sql = `delete from ${table.name} where ${table.idColumn} = $1${revisionIn(call.expected, bound)} returning 1`;
  if ((await table.query(sql, bound.values)).length === 0) {
    await refuse(table, call.expected, call.input);
  }
};

/** The update of a row, which writes only while the caller knows its revision and nothing it built on changed. */
const updateOf = (table: Table, call: ItemCall, bound: Bound): string => {
  const assignments = [...table.columnsByProperty].map(
    ([property, column]) => `${column.name} = ${bound.mark(sqlValueAt(call.input, property))}`,
  );
  if (table.keepsRevision) {
    assignments.push(`${REVISION} = ${bound.mark(crypto.randomUUID())}`);
  }
  const where = `${table.idColumn} = ${bound.mark(textAt(call.input, "id"))}`;
  const conditions = `${revisionIn(call.expected, bound)}${storedIn(call, bound)}${unchangedIn(table, call.unchanged, bound)}`;
  return `update ${table.name} set ${assignments.join(", ")} where ${where}${conditions} returning 1`;
};

/** The condition that the row still has a revision the caller knows. */
const revisionIn = (expected: Tags | undefined, bound: Bound): string => {
  if (expected === undefined || expected.isAny) {
    return "";
  }
  if (expected.revisions.length === 0) {
    return " and false";
  }
  return ` and ${REVISION} in (${expected.revisions.map(bound.mark).join(", ")})`;
};

/** The condition that the row still is the one that the rules have read; a row of an older table may have no revision. */
const storedIn = (call: ItemCall, bound: Bound): string =>
  call.stored === undefined
    ? ""
    : ` and ${REVISION} is not distinct from ${bound.mark(call.stored.revision)}`;

/** The condition that what a use case built on is still stored; null where it had no value. */
const unchangedIn = (table: Table, unchanged: JsonObject | undefined, bound: Bound): string => {
  const conditionOf = ([property, value]: readonly [string, Json]): string => {
    const column = columnOf(table, property).name;
    return value === null
      ? ` and ${column} is null`
      : ` and ${column} = ${bound.mark(sqlValueAt(unchanged ?? {}, property))}`;
  };
  return membersOf(unchanged).map(conditionOf).join("");
};

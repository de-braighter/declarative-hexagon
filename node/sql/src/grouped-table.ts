import {
  type GroupKey,
  type Groups,
  Measure,
  Period,
  type QuestionCondition,
  type Resource,
  SchemaType,
} from "@de-braighter/hexagon-core";
import type { Query } from "./connections.ts";
import { OPERATORS, orderedOf } from "./sql-answers.ts";
import { columnOf, type Table, tableOf } from "./table.ts";
import { sqlValueAt } from "./values.ts";

/** The groups of the items of another table, in the place of a table of their own, so that a list asks them alike. */
export const groupedTableOf = (resource: Resource, groups: Groups, source: Table, query: Query): Table => {
  const table = tableOf(resource, query);
  const keys = [...groups.by].map(([name, key]) => ({
    name: columnOf(table, name).name,
    sql: keyOf(source, key),
    type: columnOf(source, key.property).type,
  }));
  const questions = [...groups.totals].map(([name, total]) => [name, total.questionOf({})] as const);
  const totals = questions.map(([name, { measure, property = "" }]) => {
    const measured =
      measure === Measure.count ? "count(*)" : `coalesce(sum(${columnOf(source, property).name}), 0)`;
    return `${measured} as ${columnOf(table, name).name}`;
  });
  // All totals ask with the same conditions.
  const conditions = (questions[0]?.[1].conditions ?? []).map((condition) => conditionOf(source, condition));
  const where = conditions.length === 0 ? "" : ` where ${conditions.join(" and ")}`;
  const shown = [...keys.map(({ name, sql }) => `${sql} as ${name}`), ...totals].join(", ");
  const by = keys.map(({ sql }) => sql).join(", ");
  const parts = `(select ${shown} from ${source.name}${where} group by ${by}) as parts`;
  const id = keys.map(({ name, type }) => idPartOf(name, type)).join(" || '|' || ");
  return { ...table, name: `(select ${id} as ${table.idColumn}, parts.* from ${parts}) as grouped` };
};

const keyOf = (source: Table, { property, period }: GroupKey): string => {
  const column = columnOf(source, property).name;
  const year = `substring(${column}, 1, 4)`;
  const month = `substring(${column}, 6, 2)`;
  const quarter = `case when ${month} <= '03' then '-Q1' when ${month} <= '06' then '-Q2' when ${month} <= '09' then '-Q3' else '-Q4' end`;
  const keys: Readonly<Record<Period, string>> = {
    [Period.year]: year,
    [Period.quarter]: `${year} || ${quarter}`,
    [Period.month]: `substring(${column}, 1, 7)`,
  };
  return period === undefined ? column : keys[period];
};

/** One part of the id of a group, as the store in memory writes it: a tilde alone stands for no value. */
const idPartOf = (sql: string, type: string): string => {
  const isText = type === SchemaType.string;
  const text = isText ? `replace(replace(${sql}, '~', '~0'), '|', '~1')` : `cast(${sql} as varchar)`;
  return `coalesce(${text}, '~')`;
};

/** The values come from the weave file alone, and never from a caller, so they stand in the statement itself. */
const conditionOf = (source: Table, { property, comparison, holder, key }: QuestionCondition): string =>
  `${orderedOf(columnOf(source, property), comparison)} ${OPERATORS[comparison]} ${literalOf(sqlValueAt(holder, key), typeof holder[key] === "number")}`;

const literalOf = (value: string | boolean | null, isNumber: boolean): string =>
  typeof value === "string" && !isNumber ? `'${value.replaceAll("'", "''")}'` : String(value);

import {
  Comparison,
  Measure,
  plainTextOf,
  type Question,
  type QuestionCondition,
  SchemaType,
  textOfJson,
  typeOf,
} from "@de-braighter/hexagon-core";
import { byCodeOf } from "./dialect.ts";
import { type Bound, boundOf } from "./statement.ts";
import { type Column, columnOf, type Table } from "./table.ts";
import { sqlValueAt } from "./values.ts";

export const OPERATORS: Readonly<Record<Comparison, string>> = {
  [Comparison.is]: "=",
  [Comparison.below]: "<",
  [Comparison.above]: ">",
  [Comparison.atMost]: "<=",
  [Comparison.atLeast]: ">=",
};

/** The answer to a question of a rule from the table of the items that it asks. */
export const answerFrom = async (table: Table, question: Question): Promise<string | undefined> => {
  const { measure, property, conditions, except } = question;
  const bound = boundOf();
  const wanted = conditions.map((condition) => conditionOf(table, condition, bound));
  if (except !== undefined) {
    wanted.push(`${table.idColumn} <> ${bound.mark(except)}`);
  }
  const where = wanted.length === 0 ? "" : ` where ${wanted.join(" and ")}`;
  const asked = `select ${measuredOf(table, measure, property)} as answer from ${table.name}${where}`;
  const [row] = await table.query(asked, bound.values);
  if (row === undefined) {
    return undefined;
  }
  const isNumber = measure !== Measure.value || isNumberOf(table, property);
  const { answer } = row;
  return isNumber && typeof answer === "string" ? plainTextOf(answer) : textOfJson(scalarOf(answer));
};

const measuredOf = (table: Table, measure: Measure, property = ""): string => {
  if (measure === Measure.count) {
    return "count(*)";
  }
  const column = columnOf(table, property).name;
  return measure === Measure.sum ? `coalesce(sum(${column}), 0)` : column;
};

const isNumberOf = (table: Table, property = ""): boolean => {
  const type = typeOf(table.resource.properties.get(property) ?? null);
  return type === SchemaType.integer || type === SchemaType.number;
};

const conditionOf = (table: Table, condition: QuestionCondition, bound: Bound): string => {
  const { property, comparison, holder, key } = condition;
  const column = columnOf(table, property);
  return `${orderedOf(column, comparison)} ${OPERATORS[comparison]} ${bound.mark(sqlValueAt(holder, key))}`;
};

/** A column as a comparison reads it: a text that stands before or after another does so by its code. */
export const orderedOf = ({ name, type }: Column, comparison: Comparison): string =>
  comparison !== Comparison.is && type === SchemaType.string ? byCodeOf(name) : name;

const scalarOf = (value: unknown): string | boolean | null =>
  typeof value === "string" || typeof value === "boolean" ? value : null;

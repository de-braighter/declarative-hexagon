import {
  type JsonObject,
  membersOf,
  SchemaType,
  SearchParameter,
  searchableOf,
  sortPropertyOf,
  textAt,
} from "@de-braighter/hexagon-core";
import { invalidProblemOf, type ListCall } from "@de-braighter/hexagon-flow";
import { lowerOf, sortedOf } from "./dialect.ts";
import { type Bound, boundOf } from "./statement.ts";
import { columnOf, type Table } from "./table.ts";
import { sqlValueAt } from "./values.ts";

/** The parameters that say how many items and which ones, not which items match. */
const PAGING: ReadonlySet<string> = new Set([
  SearchParameter.sort,
  SearchParameter.limit,
  SearchParameter.offset,
]);

/**
 * A page of the items, as the Java build's store asks for it: every parameter other than paging is a condition, the
 * sort property orders, the id has the last word so that pages never overlap, and a second statement counts them all.
 */
export const list = async (table: Table, call: ListCall): Promise<void> => {
  const { parameters } = call.input;
  const limit = numberAt(parameters, SearchParameter.limit);
  const offset = numberAt(parameters, SearchParameter.offset);
  if ((limit !== undefined && limit < 0) || (offset !== undefined && offset < 0)) {
    throw invalidProblemOf("limit and offset must not be negative");
  }
  const bound = boundOf();
  const conditions = membersOf(parameters)
    .filter(([name]) => !PAGING.has(name))
    .map(([name]) => `(${conditionOf(table, parameters, name, bound)})`);
  const from = ` from ${table.name}${conditions.length === 0 ? "" : ` where ${conditions.join(" and ")}`}`;
  const counted = [...bound.values];
  const page = pageOf(limit, offset, bound);
  const sql = `select *${from}${orderOf(table, parameters)}${page}`;
  const items = table.itemsOf(await table.query(sql, bound.values));
  const [count] = await table.query(`select count(*) as total${from}`, counted);
  call.output = { items, total: Number(count?.total) };
};

const numberAt = (parameters: JsonObject, name: string): number | undefined => {
  const value = parameters[name];
  return typeof value === "number" ? value : undefined;
};

const conditionOf = (table: Table, parameters: JsonObject, name: string, bound: Bound): string => {
  if (name === SearchParameter.text) {
    const text = textAt(parameters, name);
    const columnsOfText = searchableOf(table.resource.properties).map(
      (property) => columnOf(table, property).name,
    );
    return columnsOfText
      .map((column) => `position(${lowerOf(`${bound.mark(text)}::varchar`)} in ${lowerOf(column)}) > 0`)
      .join(" or ");
  }
  if (table.columnsByProperty.has(name)) {
    return `${columnOf(table, name).name} = ${bound.mark(sqlValueAt(parameters, name))}`;
  }
  throw new Error(`${table.resource.path}: no hook has handled the parameter '${name}'`);
};

/** Pages are only reliable if the order is unambiguous, so the id always has the last word. */
const orderOf = (table: Table, parameters: JsonObject): string => {
  const sort = parameters[SearchParameter.sort];
  const byId = sortedOf(table.idColumn, SchemaType.string, false);
  if (typeof sort !== "string") {
    return ` order by ${byId}`;
  }
  const column = columnOf(table, sortPropertyOf(sort));
  return ` order by ${sortedOf(column.name, column.type, sort.startsWith("-"))}, ${byId}`;
};

const pageOf = (limit: number | undefined, offset: number | undefined, bound: Bound): string =>
  `${offset === undefined ? "" : ` offset ${bound.mark(offset)} rows`}${limit === undefined ? "" : ` fetch next ${bound.mark(limit)} rows only`}`;

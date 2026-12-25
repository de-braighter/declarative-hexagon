import {
  type Json,
  type JsonObject,
  type Resource,
  tracksRevision,
  typeOf,
} from "@de-braighter/hexagon-core";
import type { Query } from "./connections.ts";
import { quotedOf } from "./dialect.ts";
import { failureOf } from "./failure.ts";
import { itemOfRow, type Row } from "./values.ts";

/** One column of the table: its quoted name and the type of the contract of its property. */
export interface Column {
  readonly name: string;
  readonly type: string;
}

/** The table of one resource, as each operation of its store needs it. */
export interface Table {
  readonly resource: Resource;
  /** The quoted name of the table. */
  readonly name: string;
  readonly columnsByProperty: ReadonlyMap<string, Column>;
  readonly idColumn: string;
  readonly keepsRevision: boolean;
  /** Runs a statement, and answers a failure as the Java build does. */
  readonly query: Query;
  itemsOf(rows: readonly Row[]): JsonObject[];
}

export const tableOf = (resource: Resource, connected: Query): Table => {
  const columnOfProperty = ([property, schema]: readonly [string, Json]): [string, Column] => [
    property,
    { name: quotedOf(resource.columns.get(property) ?? property), type: typeOf(schema) },
  ];
  const columnsByProperty = new Map<string, Column>([...resource.properties].map(columnOfProperty));
  const query: Query = async (sql, values) => {
    try {
      return await connected(sql, values);
    } catch (error) {
      throw failureOf(resource, error);
    }
  };
  return {
    resource,
    name: quotedOf(resource.table),
    columnsByProperty,
    idColumn: columnsByProperty.get("id")?.name ?? quotedOf("id"),
    keepsRevision: tracksRevision(resource),
    query,
    itemsOf: (rows) => rows.map((row) => itemOfRow(resource, row)),
  };
};

/** The column of a property. */
export const columnOf = (table: Table, property: string): Column => {
  const column = table.columnsByProperty.get(property);
  if (column === undefined) {
    throw new Error(`${table.resource.path}: no column for the property '${property}'`);
  }
  return column;
};

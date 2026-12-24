import pg from "pg";
import type { PostgresAddress } from "./address.ts";
import type { Row, SqlValue } from "./values.ts";

/** A statement and its values, answered by its rows. */
export type Query = (sql: string, values?: readonly (SqlValue | number)[]) => Promise<readonly Row[]>;

/** The connections of one application: a statement takes one, and gives it back when it is answered. */
export interface Connections {
  readonly query: Query;
  close(): Promise<void>;
}

/** What a new connection must do before it serves, such as take a lock; it may refuse to serve. */
export type Join = (query: Query) => Promise<void>;

/** One connection that nobody else gets, since the locks of a start belong to it. */
export interface OneConnection {
  readonly query: Query;
  end(): Promise<void>;
}

/** The schema that the address names, in which every statement works. */
const schemaStatementOf = (address: PostgresAddress): string | undefined =>
  address.schema === undefined ? undefined : `set search_path to "${address.schema.replaceAll('"', '""')}"`;

export const oneConnectionOf = async (address: PostgresAddress): Promise<OneConnection> => {
  const client = new pg.Client(address.config);
  await client.connect();
  const query: Query = async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows;
  const schema = schemaStatementOf(address);
  try {
    if (schema !== undefined) {
      await query(schema);
    }
  } catch (error) {
    await client.end();
    throw error;
  }
  return { query, end: () => client.end() };
};

/**
 * A pool whose every new connection works in the schema of the address and has joined before it serves.
 * @param refuse throws before any statement once no connection may serve any more
 */
export const connectionsOf = (address: PostgresAddress, join: Join, refuse: () => void): Connections => {
  const pool = new pg.Pool(address.config);
  const joined = new WeakSet<pg.PoolClient>();
  const schema = schemaStatementOf(address);
  const prepare = async (client: pg.PoolClient): Promise<void> => {
    const query: Query = async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows;
    if (schema !== undefined) {
      await query(schema);
    }
    await join(query);
    joined.add(client);
  };
  const query: Query = async (sql, values) => {
    refuse();
    const client = await pool.connect();
    let isReusable = true;
    try {
      if (!joined.has(client)) {
        await prepare(client);
      }
      return (await client.query(sql, [...(values ?? [])])).rows;
    } catch (error) {
      // A connection that did not join, or whose failure is no answer of the database, is given to nobody else.
      isReusable = joined.has(client) && isAnswerOfDatabase(error);
      throw error;
    } finally {
      client.release(!isReusable);
    }
  };
  return { query, close: () => pool.end() };
};

/** An error that PostgreSQL answered names its SQL state; the connection still serves after it. */
export const isAnswerOfDatabase = (error: unknown): error is Error & { readonly code: string } =>
  error instanceof Error && "code" in error && typeof error.code === "string";

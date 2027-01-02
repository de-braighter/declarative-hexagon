import pg, { type ClientConfig } from "pg";
import { isTlsPreferred, type PostgresAddress } from "./address.ts";
import { type Lend, type Transactions, transactionsOn } from "./transactions.ts";
import type { Row, SqlValue } from "./values.ts";

/** A statement and its values, answered by its rows. */
export type Query = (
  sql: string,
  values?: readonly (SqlValue | number | Uint8Array)[],
) => Promise<readonly Row[]>;

/**
 * The connections of one application: a statement takes one, and gives it back when it is answered. Inside a
 * transaction it takes the connection of that one.
 */
export interface Connections {
  readonly query: Query;
  readonly transactions: Transactions;
  close(): Promise<void>;
}

/** What a new connection must do before it serves, such as take a lock; it may refuse to serve. */
export type Join = (query: Query) => Promise<void>;

/** What is told of a connection that the server ended while nobody used it. */
export type Report = (line: string) => void;

/**
 * One connection that nobody else gets, since the locks of a start belong to it, and the settings that reached the
 * server, which every later connection takes.
 */
export interface OneConnection {
  readonly query: Query;
  readonly config: ClientConfig;
  end(): Promise<void>;
}

/** The words of the driver of Node.js when a server without TLS is asked for it. */
const NO_TLS = "The server does not support SSL connections";

/**
 * The connection of a start. Where the address prefers TLS, as pgjdbc does unless told otherwise, a server that
 * offers none is reached without it.
 */
export const oneConnectionOf = async (address: PostgresAddress, report: Report): Promise<OneConnection> => {
  try {
    return await connectedOf(address.config, report);
  } catch (error) {
    if (!isTlsPreferred(address) || !(error instanceof Error) || error.message !== NO_TLS) {
      throw error;
    }
    return connectedOf({ ...address.config, ssl: false }, report);
  }
};

const connectedOf = async (config: ClientConfig, report: Report): Promise<OneConnection> => {
  const client = new pg.Client(config);
  // The connection holds the lock of a running instance, as in Java, which does not notice its end either.
  client.on("error", reportEndOf(report));
  await client.connect();
  const query: Query = async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows;
  return { query, config, end: () => client.end() };
};

/** An idle connection that the server ended must not end the process: the pool opens another, as Hikari does. */
const reportEndOf =
  (report: Report) =>
  (error: Error): void =>
    report(`A connection to the database ended: ${error.message}`);

/**
 * A pool whose every new connection has joined before it serves.
 * @param refuse throws before any statement once no connection may serve any more
 */
export const connectionsOf = (
  config: ClientConfig,
  join: Join,
  refuse: () => void,
  report: Report,
): Connections => {
  const pool = new pg.Pool({ ...config, max: MOST_CONNECTIONS });
  pool.on("error", reportEndOf(report));
  const joined = new WeakSet<pg.PoolClient>();
  const prepare = async (client: pg.PoolClient): Promise<void> => {
    await join(async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows);
    joined.add(client);
  };
  const lend: Lend = async (work) => {
    refuse();
    const client = await livingClientOf(pool);
    let isReusable = true;
    try {
      if (!joined.has(client)) {
        await prepare(client);
      }
      return await work(client);
    } catch (error) {
      // A connection that did not join, or that no longer answers, is given to nobody else.
      isReusable = joined.has(client) && (isAnswerOfDatabase(error) || (await isAnswering(client)));
      throw error;
    } finally {
      client.release(!isReusable);
    }
  };
  const transactions = transactionsOn(lend);
  const query: Query = (sql, values) => {
    const current = transactions.current();
    return current === undefined
      ? lend(async (client) => (await client.query(sql, [...(values ?? [])])).rows)
      : current(sql, values);
  };
  return { query, transactions, close: () => pool.end() };
};

/** How many connections the driver's pool holds at most, as it does unless told otherwise. */
const MOST_CONNECTIONS = 10;

/**
 * A connection of the pool that still reaches the server, as the Java build asks each one before it hands it out. The
 * server may have ended a connection before the driver heard of it, and each of the pool may have ended.
 */
const livingClientOf = async (pool: pg.Pool): Promise<pg.PoolClient> => {
  for (let attempt = 0; attempt < MOST_CONNECTIONS; attempt += 1) {
    const client = await pool.connect();
    if (await isAnswering(client)) {
      return client;
    }
    client.release(true);
  }
  return pool.connect();
};

/** An empty statement, which pgjdbc's isValid sends too; a connection that cannot answer it is given to nobody. */
const isAnswering = async (client: pg.PoolClient): Promise<boolean> => {
  try {
    await client.query("");
    return true;
  } catch {
    return false;
  }
};

/** An error that PostgreSQL answered names its SQL state; the connection still serves after it. */
export const isAnswerOfDatabase = (error: unknown): error is Error & { readonly code: string } =>
  error instanceof Error && "code" in error && typeof error.code === "string";

import type { Resource } from "@de-braighter/hexagon-core";
import type { PostgresAddress } from "./address.ts";
import {
  type Connections,
  connectionsOf,
  isAnswerOfDatabase,
  type OneConnection,
  oneConnectionOf,
  type Query,
} from "./connections.ts";
import { databaseWordsOf } from "./database-words.ts";
import { isFittingName } from "./dialect.ts";
import { wantedOf } from "./fingerprint.ts";
import { isSameMade, type Made, madeOf } from "./record.ts";
import { followContract } from "./tables.ts";

/** Two locks of a schema, as the Java build takes them: starts wait for each other, and nothing changes while an instance runs. */
const START = "1751480423, hashtext(current_schema())";
const RUNNING = "1751480424, hashtext(current_schema())";
/** How long a start waits for another one, or for a long read such as a backup, in milliseconds. */
const PATIENCE = 60_000;
const NOT_AVAILABLE = "55P03";
const OUTDATED = "The database has been changed for another version of the application. Start this one again";

/** The tables of an application that has its database for itself, prepared at its start (OwnTables of the Java build). */
export interface OwnTables {
  /** The connections that serve the stores; each new one checks that the tables are still those of this start. */
  readonly connections: Connections;
  close(): Promise<void>;
}

/**
 * Prepares the tables of the resources, as the Java build's OwnTables does on PostgreSQL: waits for another start,
 * makes what the contract asks for, and holds a lock while the application runs. Answers the problems that stop
 * the start, in the Java build's words, or the tables. What is worth knowing goes to `says`.
 */
export const prepareOwnTables = async (
  address: PostgresAddress,
  resources: readonly Resource[],
  says: (line: string) => void,
): Promise<readonly string[] | OwnTables> => {
  const problems = longNameProblemsOf(resources);
  if (problems.length > 0) {
    return problems;
  }
  const running = await oneConnectionOf(address, says).catch(failed);
  try {
    const made = await preparedOf(running.query, resources, problems);
    if (made === undefined) {
      await running.end();
      return problems;
    }
    await running.query(`select pg_advisory_lock_shared(${RUNNING})`);
    await running.query(`select pg_advisory_unlock(${START})`);
    return ownTablesOf(running, made, says);
  } catch (error) {
    await running.end().catch(() => undefined);
    throw failed(error);
  }
};

/** The record after the start has followed the contract, or undefined with its problems. */
const preparedOf = async (
  query: Query,
  resources: readonly Resource[],
  problems: string[],
): Promise<Made | undefined> => {
  if (!(await isStartLocked(query, problems))) {
    return undefined;
  }
  await query("begin");
  try {
    await query(`set local lock_timeout = ${PATIENCE}`);
    const made = await followInTime(query, resources, problems);
    await query(problems.length === 0 ? "commit" : "rollback");
    return problems.length === 0 ? made : undefined;
  } catch (error) {
    await query("rollback");
    throw error;
  }
};

/** Every part holds this lock until all are prepared, so a wait without an end could be one for itself. */
const isStartLocked = async (query: Query, problems: string[]): Promise<boolean> => {
  await query(`set lock_timeout = ${PATIENCE}`);
  try {
    await query(`select pg_advisory_lock(${START})`);
  } catch (error) {
    if (!isAnswerOfDatabase(error) || error.code !== NOT_AVAILABLE) {
      throw error;
    }
    problems.push(
      "Another start still works on the same tables. If it is none of this application, two parts have the same database. Otherwise start this one again later",
    );
    return false;
  }
  await query("reset lock_timeout");
  return true;
};

const followInTime = async (
  query: Query,
  resources: readonly Resource[],
  problems: string[],
): Promise<Made | undefined> => {
  try {
    return await followContract(query, resources, problems, RUNNING);
  } catch (error) {
    if (!isAnswerOfDatabase(error) || error.code !== NOT_AVAILABLE) {
      throw error;
    }
    problems.push(
      "The tables have to change, and somebody else reads or writes the tables for a long time, such as a backup. Start again when that has come to its end",
    );
    return undefined;
  }
};

/** While a connection is open, nobody changes the tables; while there was none, somebody may have. */
const ownTablesOf = (running: OneConnection, made: Made, says: (line: string) => void): OwnTables => {
  let isOutdated = false;
  const refuse = (): void => {
    if (isOutdated) {
      throw new Error(OUTDATED);
    }
  };
  const join = async (query: Query): Promise<void> => {
    await query(`select pg_advisory_lock_shared(${RUNNING})`);
    if (!isSameMade(await madeOf(query), made)) {
      says(OUTDATED);
      isOutdated = true;
      throw new Error(OUTDATED);
    }
  };
  const connections = connectionsOf(running.config, join, refuse, says);
  return {
    connections,
    close: async () => {
      await connections.close();
      await running.end();
    },
  };
};

const longNameProblemsOf = (resources: readonly Resource[]): string[] =>
  [...wantedOf(resources)]
    .flatMap(longNamesOfTable)
    .map((name) => `The name '${name}' is too long for the database`);

const longNamesOfTable = ([table, columns]: readonly [string, ReadonlyMap<string, string>]): string[] =>
  [...columns.keys(), table].filter((name) => !isFittingName(name));

const failed = (error: unknown): never => {
  throw new Error(`The tables could not be prepared: ${databaseWordsOf(error)}`);
};

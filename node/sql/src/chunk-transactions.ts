import type pg from "pg";
import type { Query } from "./connections.ts";

/** Runs a work in one transaction of its own, which commits when the work answers and rolls back when it throws. */
export type Transact = <Answer>(work: (query: Query) => Promise<Answer>) => Promise<Answer>;

/** The transactions of the stores of chunks on a pool, as Java's ChunkTransactions runs them. */
export const transactionsOf =
  (pool: pg.Pool): Transact =>
  async (work) => {
    const client = await pool.connect();
    const query: Query = async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows;
    try {
      await client.query("begin");
      const answer = await work(query);
      await client.query("commit");
      client.release();
      return answer;
    } catch (failure) {
      await rollBack(client);
      throw failure;
    }
  };

/**
 * Rolls back and gives the connection back; one whose rollback failed is closed instead, as Java closes its own.
 * The failure that asked for the rollback is the one that is thrown.
 */
const rollBack = async (client: pg.PoolClient): Promise<void> => {
  try {
    await client.query("rollback");
    client.release();
  } catch (rollbackFailure) {
    client.release(rollbackFailure instanceof Error ? rollbackFailure : true);
  }
};

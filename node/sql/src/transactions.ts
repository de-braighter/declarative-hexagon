import { AsyncLocalStorage } from "node:async_hooks";
import type pg from "pg";
import type { Query } from "./connections.ts";

/** One transaction under way: its statements, and what has to happen once it is stored. */
interface UnderWay {
  readonly query: Query;
  readonly afterCommit: (() => void)[];
}

/** Lends a connection to a work and takes it back, whatever comes of the work. */
export type Lend = <Answer>(work: (client: pg.PoolClient) => Promise<Answer>) => Promise<Answer>;

/**
 * The transactions on the connections of an application. A statement belongs to the transaction in which its caller
 * runs, so the stores need not know of it. The transaction follows the calls, also over an await.
 */
export interface Transactions {
  /** The statements of the transaction under way for whoever asks, or undefined where there is none. */
  current(): Query | undefined;
  /** Runs the work in one transaction, or in the one under way. It is stored when the work answers. */
  transact<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  /** Does the work once the transaction under way is stored. If it is not stored, the work is never done. */
  afterCommit(work: () => void): void;
  /** Runs the work as if no transaction were under way. */
  outside<Answer>(work: () => Promise<Answer>): Promise<Answer>;
}

export const transactionsOn = (lend: Lend): Transactions => {
  const underWay = new AsyncLocalStorage<UnderWay | undefined>();
  const begun = async <Answer>(work: () => Promise<Answer>): Promise<Answer> => {
    const afterCommit: (() => void)[] = [];
    const answer = await lend(async (client) => {
      const query: Query = async (sql, values) => (await client.query(sql, [...(values ?? [])])).rows;
      await query("begin");
      try {
        const answered = await underWay.run({ query, afterCommit }, work);
        await query("commit");
        return answered;
      } catch (failure) {
        // A connection that cannot roll back is closed by its lender, which ends the transaction as well.
        await query("rollback").catch(() => undefined);
        throw failure;
      }
    });
    for (const next of afterCommit) {
      next();
    }
    return answer;
  };
  return {
    current: () => underWay.getStore()?.query,
    transact: (work) => (underWay.getStore() === undefined ? begun(work) : work()),
    afterCommit: (work) => {
      const now = underWay.getStore();
      if (now === undefined) {
        work();
      } else {
        now.afterCommit.push(work);
      }
    },
    outside: (work) => underWay.run(undefined, work),
  };
};

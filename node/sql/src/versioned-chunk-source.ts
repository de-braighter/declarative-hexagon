import { randomUUID } from "node:crypto";
import { ChunkRefusal, type Delivery, deliveryOf, type Source } from "@de-braighter/hexagon-chunks";
import { exactTextOf, type RecordValue, type Value, valueOfExactText } from "@de-braighter/hexagon-rules";
import { textAt } from "./chunk-rows.ts";
import { checkedPriceOf, plainTextOf } from "./chunk-texts.ts";
import type { Transact } from "./chunk-transactions.ts";
import type { Query } from "./connections.ts";
import {
  advanceRevision,
  itemsAfter,
  lockRevision,
  offer,
  type Progress,
  progressOf,
  retire,
  VERSIONED_TABLES,
} from "./versioned-chunk-tables.ts";

/** The largest limit is Java's largest int less one, since the source reads one item more than it offers. */
const LARGEST_LIMIT = 2_147_483_646;

/** The pages of one run: its first token, and the source's request and acknowledgement. */
export interface ChunkSession extends Source {
  readonly first: string;
  /** Ends the run: it cannot go on, and no longer keeps the versions it would have read. */
  cancel(): Promise<void>;
}

/**
 * A versioned feed in PostgreSQL ordered by price and id, as Java's VersionedChunkSource keeps it: each run reads
 * the revision it opened at, and the old versions stay while a run still needs them.
 */
export interface VersionedChunkSource {
  put(id: string, price: string, item: RecordValue): Promise<void>;
  remove(id: string): Promise<void>;
  /** Opens a run, or the same run again with its first token and its pinned revision. */
  open(run: string): Promise<ChunkSession>;
  /** Deletes the retired versions that no open run can still be offered, and answers how many. */
  collect(): Promise<number>;
}

export const versionedChunkSourceOf = async (transact: Transact): Promise<VersionedChunkSource> => {
  await transact(createTables);
  return {
    put: async (id, price, item) => {
      plainTextOf(id);
      checkedPriceOf(price);
      const payload = exactTextOf(item);
      await transact((query) => putItem(query, id, price, payload));
    },
    remove: async (id) => {
      plainTextOf(id);
      await transact(async (query) => retire(query, id, await advanceRevision(query)));
    },
    open: async (run) => {
      plainTextOf(run);
      return sessionOf(transact, run, await transact((query) => openReader(query, run)));
    },
    collect: () => transact(collectRetired),
  };
};

const createTables = async (query: Query): Promise<void> => {
  for (const statement of VERSIONED_TABLES) {
    await query(statement);
  }
};

const putItem = async (query: Query, id: string, price: string, payload: string): Promise<void> => {
  const revision = await advanceRevision(query);
  await retire(query, id, revision);
  await query("insert into hexagon_chunk_version(item_id,price,payload,born) values ($1,$2,$3,$4)", [
    id,
    price,
    payload,
    revision.toString(),
  ]);
};

const openReader = async (query: Query, run: string): Promise<string> => {
  const revision = await lockRevision(query);
  const row = (await query("select first_token from hexagon_chunk_reader where run_id=$1", [run]))[0];
  if (row !== undefined) {
    return textAt(row, "first_token");
  }
  const first = randomUUID();
  await query(
    "insert into hexagon_chunk_reader(run_id,pinned,first_token,delivery_token,done) values ($1,$2,$3,$4,false)",
    [run, revision.toString(), first, first],
  );
  return first;
};

const COLLECT = `delete from hexagon_chunk_version v where v.retired is not null
  and not exists (
    select 1 from hexagon_chunk_reader r
    where not r.done and not r.cancelled and v.born<=r.pinned and r.pinned<v.retired
    and (r.last_id is null or v.price>r.last_price or (v.price=r.last_price and v.item_id>r.last_id)))
  returning 1 as gone`;

const collectRetired = async (query: Query): Promise<number> => {
  await lockRevision(query);
  return (await query(COLLECT)).length;
};

const sessionOf = (transact: Transact, run: string, first: string): ChunkSession => ({
  first,
  request: async (token, limit) => {
    if (!Number.isInteger(limit) || limit < 1 || limit > LARGEST_LIMIT) {
      throw new ChunkRefusal("invalid chunk limit");
    }
    return transact((query) => deliver(query, run, token, limit));
  },
  finish: (token) => transact((query) => finishRun(query, run, token)),
  cancel: () => transact((query) => cancelRun(query, run)),
});

/** The delivery of the token, offered again while the next is not asked for. Fetch and acknowledgement are one. */
const deliver = async (query: Query, run: string, token: string, limit: number): Promise<Delivery> => {
  await lockRevision(query);
  const progress = await progressOf(query, run);
  if (progress.isDone || progress.isCancelled) {
    throw new ChunkRefusal("closed run");
  }
  let after = progress.cursor;
  if (progress.offered !== null) {
    if (token === progress.token) {
      return offeredDeliveryOf(progress, progress.offered);
    }
    if (token !== progress.successor) {
      throw new ChunkRefusal("unexpected successor");
    }
    after = progress.offeredCursor;
  } else if (token !== progress.token) {
    throw new ChunkRefusal("unexpected delivery token");
  }
  const rows = await itemsAfter(query, progress.pinned, after, limit + 1);
  const hasMore = rows.length > limit;
  const page = hasMore ? rows.slice(0, limit) : rows;
  const items = page.map((row) => row.item);
  const next = hasMore ? randomUUID() : null;
  const end = page.at(-1)?.cursor ?? after;
  await offer(query, run, { token, after, end, offered: exactTextOf(items), successor: next });
  return deliveryOf(token, items, next);
};

const offeredDeliveryOf = (progress: Progress, offered: string): Delivery => {
  const items = valueOfExactText(offered);
  // The table holds only lists that a delivery wrote, as Java's cast trusts them.
  return deliveryOf(progress.token, items as readonly Value[], progress.successor);
};

const finishRun = async (query: Query, run: string, token: string): Promise<void> => {
  await lockRevision(query);
  const progress = await progressOf(query, run);
  if (progress.isCancelled || token !== progress.token || progress.successor !== null) {
    throw new ChunkRefusal("unexpected final acknowledgement");
  }
  if (progress.isDone) {
    return;
  }
  if (progress.offered === null) {
    throw new ChunkRefusal("no final delivery");
  }
  await query("update hexagon_chunk_reader set done=true, offered_items=null where run_id=$1", [run]);
};

const cancelRun = async (query: Query, run: string): Promise<void> => {
  await lockRevision(query);
  const progress = await progressOf(query, run);
  if (progress.isDone) {
    throw new ChunkRefusal("completed run");
  }
  if (!progress.isCancelled) {
    await query("update hexagon_chunk_reader set cancelled=true, offered_items=null where run_id=$1", [run]);
  }
};

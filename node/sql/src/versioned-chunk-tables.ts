import { ChunkRefusal } from "@de-braighter/hexagon-chunks";
import { isRecord, type RecordValue, valueOfExactText } from "@de-braighter/hexagon-rules";
import { isTrueAt, longAt, textAt, textOrNullAt } from "./chunk-rows.ts";
import type { Query } from "./connections.ts";
import type { Row } from "./values.ts";

/** The tables of the versioned source, as Java's VersionedChunkSource makes them on PostgreSQL. */
export const VERSIONED_TABLES: readonly string[] = [
  "create table if not exists hexagon_chunk_revision (slot int primary key check(slot=1), revision bigint not null)",
  "insert into hexagon_chunk_revision select 1,0 where not exists (select 1 from hexagon_chunk_revision where slot=1)",
  `create table if not exists hexagon_chunk_version (
    item_id varchar not null, price numeric not null, payload text not null,
    born bigint not null, retired bigint,
    primary key(item_id,born), check(retired is null or retired>born))`,
  `create table if not exists hexagon_chunk_reader (
    run_id varchar primary key, pinned bigint not null,
    first_token varchar not null, delivery_token varchar not null, done boolean not null,
    cancelled boolean not null default false,
    last_price numeric, last_id varchar,
    offered_items text, successor varchar,
    offered_price numeric, offered_id varchar,
    check((last_price is null)=(last_id is null)),
    check((offered_price is null)=(offered_id is null)))`,
  "create index if not exists hexagon_chunk_order on hexagon_chunk_version(price,item_id,born,retired)",
];

/** Where a reader stands: the price and the id of the last item it has been offered past. */
export interface Cursor {
  readonly price: string;
  readonly id: string;
}

/** One item of a page, with the cursor after it. */
export interface Item {
  readonly cursor: Cursor;
  readonly item: RecordValue;
}

/** What the table of readers keeps of one run. */
export interface Progress {
  readonly pinned: bigint;
  readonly token: string;
  readonly isDone: boolean;
  readonly isCancelled: boolean;
  readonly cursor: Cursor | null;
  readonly offered: string | null;
  readonly successor: string | null;
  readonly offeredCursor: Cursor | null;
}

/** The revision of the source, with its row locked until the transaction ends. */
export const lockRevision = async (query: Query): Promise<bigint> => {
  const row = (await query("select revision from hexagon_chunk_revision where slot=1 for update"))[0];
  if (row === undefined) {
    throw new ChunkRefusal("missing source revision");
  }
  return longAt(row, "revision");
};

export const advanceRevision = async (query: Query): Promise<bigint> => {
  const revision = (await lockRevision(query)) + 1n;
  await query("update hexagon_chunk_revision set revision=$1 where slot=1", [revision.toString()]);
  return revision;
};

export const retire = async (query: Query, id: string, revision: bigint): Promise<void> => {
  await query("update hexagon_chunk_version set retired=$1 where item_id=$2 and retired is null", [
    revision.toString(),
    id,
  ]);
};

const cursorOf = (price: string | null, id: string | null): Cursor | null =>
  id === null || price === null ? null : { price, id };

const PROGRESS = `select pinned,delivery_token,done,cancelled,last_price,last_id,offered_items,successor,offered_price,offered_id
  from hexagon_chunk_reader where run_id=$1`;

export const progressOf = async (query: Query, run: string): Promise<Progress> => {
  const row = (await query(PROGRESS, [run]))[0];
  if (row === undefined) {
    throw new ChunkRefusal("unknown source run");
  }
  return {
    pinned: longAt(row, "pinned"),
    token: textAt(row, "delivery_token"),
    isDone: isTrueAt(row, "done"),
    isCancelled: isTrueAt(row, "cancelled"),
    cursor: cursorOf(textOrNullAt(row, "last_price"), textOrNullAt(row, "last_id")),
    offered: textOrNullAt(row, "offered_items"),
    successor: textOrNullAt(row, "successor"),
    offeredCursor: cursorOf(textOrNullAt(row, "offered_price"), textOrNullAt(row, "offered_id")),
  };
};

const VISIBLE =
  "select price,item_id,payload from hexagon_chunk_version where born<=$1 and (retired is null or $1<retired)";

/** The items that the pinned revision sees after the cursor, in the order of price and id, at most so many. */
export const itemsAfter = async (
  query: Query,
  pinned: bigint,
  after: Cursor | null,
  most: number,
): Promise<Item[]> => {
  const rows =
    after === null
      ? await query(`${VISIBLE} order by price,item_id fetch first $2 rows only`, [pinned.toString(), most])
      : await query(
          `${VISIBLE} and (price>$2 or (price=$3 and item_id>$4)) order by price,item_id fetch first $5 rows only`,
          [pinned.toString(), after.price, after.price, after.id, most],
        );
  return rows.map(itemOf);
};

const itemOf = (row: Row): Item => {
  const item = valueOfExactText(textAt(row, "payload"));
  if (item === null || !isRecord(item)) {
    throw new ChunkRefusal("expected checkpoint record");
  }
  return { cursor: { price: textAt(row, "price"), id: textAt(row, "item_id") }, item };
};

/** What a reader has been offered: its delivery's token, the cursors before and after it, its items and successor. */
export interface Offer {
  readonly token: string;
  readonly after: Cursor | null;
  readonly end: Cursor | null;
  readonly offered: string;
  readonly successor: string | null;
}

const OFFER = `update hexagon_chunk_reader
  set delivery_token=$1, last_price=$2, last_id=$3, offered_items=$4, successor=$5, offered_price=$6, offered_id=$7
  where run_id=$8`;

export const offer = async (query: Query, run: string, offered: Offer): Promise<void> => {
  const { token, after, end, successor } = offered;
  await query(OFFER, [
    token,
    after?.price ?? null,
    after?.id ?? null,
    offered.offered,
    successor,
    end?.price ?? null,
    end?.id ?? null,
    run,
  ]);
};

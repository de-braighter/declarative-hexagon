import {
  type Checkpoints,
  ChunkRefusal,
  type Phase,
  type State,
  stateOf,
} from "@de-braighter/hexagon-chunks";
import { longAt, textAt, textOrNullAt } from "./chunk-rows.ts";
import { plainTextOf } from "./chunk-texts.ts";
import type { Transact } from "./chunk-transactions.ts";
import type { Query } from "./connections.ts";

const CREATE = `create table if not exists hexagon_chunk_checkpoint (
  run_id varchar primary key, first_token varchar not null,
  revision bigint not null, phase varchar not null, next_token varchar not null,
  checkpoint text, result text)`;
const INSERT = `insert into hexagon_chunk_checkpoint (run_id,first_token,revision,phase,next_token)
  select $1,$2,0,'READING',$3 where not exists (select 1 from hexagon_chunk_checkpoint where run_id=$4)`;
const FIRST = "select first_token from hexagon_chunk_checkpoint where run_id=$1";
const LOAD =
  "select revision,phase,next_token,checkpoint,result from hexagon_chunk_checkpoint where run_id=$1";
const UPDATE = `update hexagon_chunk_checkpoint set revision=$1,phase=$2,next_token=$3,checkpoint=$4,result=$5
  where run_id=$6 and revision=$7`;

/**
 * The durable state of one run of the worker in PostgreSQL, as Java's SqlChunkCheckpoint keeps it: a run belongs to
 * the delivery whose first token started it, and each commit moves its revision by one.
 */
export const chunkCheckpointsOf = async (
  transact: Transact,
  run: string,
  first: string,
): Promise<Checkpoints> => {
  plainTextOf(run);
  plainTextOf(first);
  await transact((query) => startRun(query, run, first));
  return {
    load: () => transact((query) => loadState(query, run)),
    commit: (expected, next) => commitState(transact, run, expected, next),
  };
};

/** Starts the run at its first token, or finds it started there; a run of another delivery is refused. */
const startRun = async (query: Query, run: string, first: string): Promise<void> => {
  await query(CREATE);
  await query(INSERT, [run, first, first, run]);
  const rows = await query(FIRST, [run]);
  if (rows[0] === undefined || textAt(rows[0], "first_token") !== first) {
    throw new ChunkRefusal("worker run belongs to another delivery");
  }
};

const loadState = async (query: Query, run: string): Promise<State> => {
  const row = (await query(LOAD, [run]))[0];
  if (row === undefined) {
    throw new ChunkRefusal("unknown worker run");
  }
  // The table holds only the phases that a state names, as Java's Phase.valueOf reads them.
  const phase = textAt(row, "phase") as Phase;
  return stateOf(
    longAt(row, "revision"),
    phase,
    textAt(row, "next_token"),
    textOrNullAt(row, "checkpoint"),
    textOrNullAt(row, "result"),
  );
};

const commitState = async (
  transact: Transact,
  run: string,
  expected: State,
  next: State,
): Promise<boolean> => {
  if (next.revision !== expected.revision + 1n) {
    throw new ChunkRefusal("invalid checkpoint advance");
  }
  plainTextOf(next.token);
  for (const text of [next.checkpoint, next.result]) {
    if (text !== null) {
      plainTextOf(text);
    }
  }
  const values = [
    next.revision.toString(),
    next.phase,
    next.token,
    next.checkpoint,
    next.result,
    run,
    expected.revision.toString(),
  ];
  return transact(async (query) => (await query(`${UPDATE} returning 1 as moved`, values)).length === 1);
};

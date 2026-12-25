import {
  checkpointAfter,
  exactTextOf,
  isStreamable,
  type Plan,
  resultOfCheckpoint,
  type Value,
  valueOfExactText,
} from "@de-braighter/hexagon-rules";
import type { Fold } from "./ports.ts";
import { refuseUnless } from "./refusal.ts";

/** The fold of a streamable rule as the interpreter runs it, as Java's ChunkWorker.interpreted gives it. */
export function interpretedFoldOf(plan: Plan): Fold {
  refuseUnless(isStreamable(plan), "expected a streamable array fold");
  return {
    advance: (checkpoint, page) => checkpointAfter(plan, checkpoint, recordOf(valueOfExactText(page))),
    finish: (checkpoint) => exactTextOf(resultOfCheckpoint(plan, checkpoint)),
  };
}

/** A page is always a record, since the worker writes it of the context and the input's items. */
const recordOf = (value: Value): ReadonlyMap<string, Value> => {
  refuseUnless(value instanceof Map, "expected checkpoint record");
  return value;
};

import { refuseUnless } from "./refusal.ts";

/** Where a run of the worker stands: reading pages, the last one folded but not yet acknowledged, or done. */
export const Phase = { reading: "READING", finalPending: "FINAL_PENDING", done: "DONE" } as const;
export type Phase = (typeof Phase)[keyof typeof Phase];

/** The largest revision, Java's largest `long`: a step past it is refused, as Java's overflow is. */
const LARGEST_REVISION = 2n ** 63n - 1n;

/**
 * What a store of checkpoints keeps of one run. The revision is a bigint, so that it counts exactly as far as Java's
 * `long`. The token is the next one to ask for while reading, and the token of the last delivery afterwards. The
 * checkpoint and the result are exact texts of the rule.
 */
export interface State {
  readonly revision: bigint;
  readonly phase: Phase;
  readonly token: string;
  readonly checkpoint: string | null;
  readonly result: string | null;
}

const PHASES: readonly string[] = Object.values(Phase);

/** A state that keeps the rules of Java's ChunkWorker.State, or a refusal in its words. */
export function stateOf(
  revision: bigint,
  phase: Phase,
  token: string,
  checkpoint: string | null,
  result: string | null,
): State {
  refuseUnless(revision >= 0n && revision <= LARGEST_REVISION, "invalid checkpoint revision");
  // Java's record cannot hold another phase; a port of this build may still answer one.
  refuseUnless(PHASES.includes(phase), "invalid worker phase");
  const isReading = phase === Phase.reading;
  refuseUnless(isReading ? result === null : checkpoint !== null && result !== null, "invalid worker phase");
  return { revision, phase, token, checkpoint, result };
}

/** A state that a port answered, checked as Java's record checks every state it holds. */
export const checkedStateOf = (state: State): State =>
  stateOf(state.revision, state.phase, state.token, state.checkpoint, state.result);

import { exactTextOf, type Value, valueOfExactText } from "@de-braighter/hexagon-rules";
import { type Checkpoints, type Delivery, deliveryOf, type Fold, type Source } from "./ports.ts";
import { refuseUnless } from "./refusal.ts";
import { checkedStateOf, Phase, type State, stateOf } from "./state.ts";

/** The largest limit of a page that the Java build takes; its own largest integer is refused. */
const LARGEST_LIMIT = 2_147_483_646;

/** What a worker folds: its source, its store, the rule, the input that takes the items, the rest, and the limit. */
export interface ChunkBinding {
  readonly source: Source;
  readonly checkpoints: Checkpoints;
  readonly fold: Fold;
  readonly input: string;
  readonly context: ReadonlyMap<string, Value>;
  readonly limit: number;
}

/** A worker that folds the pages of a source one recoverable step at a time. */
export interface ChunkWorker {
  /** One step. A caller may stop and start again between any two commits. */
  step(): Promise<State>;
  /** Steps until the run is done, and answers the rule's value. */
  run(): Promise<Value>;
}

/** The worker of a binding, refused as Java refuses it when the context holds the input or the limit is out of range. */
export function chunkWorkerOf(binding: ChunkBinding): ChunkWorker {
  const isLimitInRange =
    Number.isInteger(binding.limit) && binding.limit >= 1 && binding.limit <= LARGEST_LIMIT;
  refuseUnless(!binding.context.has(binding.input) && isLimitInRange, "invalid chunk binding");
  // The context is kept as its exact text reads back, so every page carries the same values.
  const context = valueOfExactText(exactTextOf(binding.context));
  refuseUnless(context instanceof Map, "expected checkpoint record");
  const worker = { ...binding, context };
  const step = (): Promise<State> => takeStep(worker);
  return { step, run: () => runToTheEnd(step) };
}

async function runToTheEnd(step: () => Promise<State>): Promise<Value> {
  let state = await step();
  while (state.phase !== Phase.done) {
    state = await step();
  }
  refuseUnless(state.result !== null, "invalid worker phase");
  return valueOfExactText(state.result);
}

async function takeStep(binding: ChunkBinding): Promise<State> {
  const saved = await loadState(binding.checkpoints);
  if (saved.phase === Phase.done) {
    return saved;
  }
  if (saved.phase === Phase.finalPending) {
    await binding.source.finish(saved.token);
    const done = stateOf(saved.revision + 1n, Phase.done, saved.token, saved.checkpoint, saved.result);
    return commitOrReload(binding.checkpoints, saved, done);
  }
  const answer = await requestPage(binding, saved);
  if ("current" in answer) {
    return answer.current;
  }
  refuseUnless(saved.token === answer.delivery.token, "unexpected delivery");
  return commitOrReload(binding.checkpoints, saved, nextStateOf(binding, saved, answer.delivery));
}

/** What a request gives: the delivery, or the state of another worker that went on while the request failed. */
type PageAnswer = { readonly delivery: Delivery } | { readonly current: State };

/**
 * The delivery for the saved token. Where the request fails, another worker may have committed progress and
 * acknowledged this worker's stale token, so the stored state answers when it moved on.
 */
async function requestPage(binding: ChunkBinding, saved: State): Promise<PageAnswer> {
  let delivery: Delivery;
  try {
    delivery = await binding.source.request(saved.token, binding.limit);
  } catch (rejection) {
    const current = await loadOrRethrow(binding.checkpoints, rejection);
    if (current.revision > saved.revision) {
      return { current };
    }
    throw rejection;
  }
  // A source of this build need not build its delivery by deliveryOf, which Java's record always runs.
  return { delivery: deliveryOf(delivery.token, delivery.items, delivery.next) };
}

/** The stored state; where it cannot be read, the request's own failure is what the caller hears, as in Java. */
async function loadOrRethrow(checkpoints: Checkpoints, rejection: unknown): Promise<State> {
  try {
    return await loadState(checkpoints);
  } catch (reloadFailure) {
    attachReloadFailure(rejection, reloadFailure);
    throw rejection;
  }
}

/** Lets the request's failure carry the failure of the reload, as Java's suppressed exception does. */
function attachReloadFailure(rejection: unknown, reloadFailure: unknown): void {
  if (rejection instanceof Error && rejection.cause === undefined) {
    rejection.cause = reloadFailure;
  }
}

const loadState = async (checkpoints: Checkpoints): Promise<State> =>
  checkedStateOf(await checkpoints.load());

function nextStateOf(binding: ChunkBinding, saved: State, delivery: Delivery): State {
  const page = new Map(binding.context);
  page.set(binding.input, [...delivery.items]);
  const checkpoint = binding.fold.advance(saved.checkpoint, exactTextOf(page));
  const revision = saved.revision + 1n;
  if (delivery.next === null) {
    return stateOf(revision, Phase.finalPending, delivery.token, checkpoint, binding.fold.finish(checkpoint));
  }
  return stateOf(revision, Phase.reading, delivery.next, checkpoint, null);
}

/** Only durable progress allows the next request or the last acknowledgement; a lost race reads what won. */
async function commitOrReload(checkpoints: Checkpoints, saved: State, next: State): Promise<State> {
  return (await checkpoints.commit(saved, next)) ? next : loadState(checkpoints);
}

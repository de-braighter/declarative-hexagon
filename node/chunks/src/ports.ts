import type { Value } from "@de-braighter/hexagon-rules";
import { refuseUnless } from "./refusal.ts";
import type { State } from "./state.ts";

/** One page that a source delivers for a token, and the token of the next page, or null for the last. */
export interface Delivery {
  readonly token: string;
  readonly items: readonly Value[];
  readonly next: string | null;
}

/** A delivery, refused where it names its own token as the next, which would read the same page forever. */
export function deliveryOf(token: string, items: readonly Value[], next: string | null): Delivery {
  refuseUnless(token !== next, "repeated continuation");
  return { token, items, next };
}

/** The paged source. Each answer must be durable before it returns, together with the acknowledgement before it. */
export interface Source {
  request(token: string, limit: number): Promise<Delivery>;
  /** Acknowledges the last delivery, also an empty one. A second call must do no harm. */
  finish(token: string): Promise<void>;
}

/** The store of one run's state. */
export interface Checkpoints {
  load(): Promise<State>;
  /** Commits the next state at once if the expected state is still the stored one, and answers whether it did. */
  commit(expected: State, next: State): Promise<boolean>;
}

/** A fold over exact texts, so that every way of running a rule can go on from the same checkpoint. */
export interface Fold {
  advance(checkpoint: string | null, page: string): string;
  finish(checkpoint: string): string;
}

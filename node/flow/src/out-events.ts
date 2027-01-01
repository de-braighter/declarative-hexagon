import type { JsonObject, Operation } from "@de-braighter/hexagon-core";

/**
 * The driven port through which a use case announces its changes, beside the store that keeps them. It knows no
 * broker: an adapter decides what an event is, whom it reaches, and whether it is kept together with the change.
 */
export interface OutEvents {
  /**
   * Refuses the item that an operation is about to write, or for a delete the one it removes, if its event could
   * not be announced. The use case asks right before the store writes, so that a refusal stores nothing.
   */
  check(operation: Operation, item: JsonObject): void;
  /**
   * Carries out a change and announces the item it answers. The change runs inside the port, so that an adapter that
   * keeps its events beside the items can store both or neither.
   */
  announce(operation: Operation, change: () => Promise<JsonObject>): Promise<JsonObject>;
  /** Runs a work of several changes, and lets nothing of it out before all of it is stored. */
  together<Answer>(work: () => Promise<Answer>): Promise<Answer>;
}

/** The events of a resource that announces nothing. */
export const NO_OUT_EVENTS: OutEvents = {
  check: () => undefined,
  announce: (_operation, change) => change(),
  together: (work) => work(),
};

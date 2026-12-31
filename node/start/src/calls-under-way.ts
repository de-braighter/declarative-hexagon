import { AsyncLocalStorage } from "node:async_hooks";
import { randomUUID } from "node:crypto";
import type { Offer } from "@de-braighter/hexagon-flow";
import { FoundItems } from "./found-items.ts";

/** A request or a message that the application works on. What it causes meanwhile carries its id. */
export interface CallUnderWay {
  readonly id: string;
  /** What was called, such as POST /loans/{id}/accept, or the receiver of the message, once it is known. */
  operation?: string;
  /** The items that it has read, as they were before it, where somebody records them. A call inside adds to them. */
  readonly found: FoundItems;
  /** The path as the contract writes it, such as /loans/{id}, once it is found there. */
  path?: string;
  /** The operation that it has reached, whichever door it came by, and the status that this one ended with. */
  reached?: { readonly offer: Offer; readonly status: number };
}

const callsUnderWay = new AsyncLocalStorage<CallUnderWay>();

/** The call that the program works on at this moment, or undefined outside of every call, such as at the start. */
export const callUnderWay = (): CallUnderWay | undefined => callsUnderWay.getStore();

/**
 * Does the work as a call of its own.
 * @param operation what it does, where that is known already
 */
export const asCall = <Result>(
  work: (call: CallUnderWay) => Promise<Result>,
  operation?: string,
): Promise<Result> => {
  const call: CallUnderWay = {
    id: randomUUID(),
    found: callUnderWay()?.found ?? new FoundItems(),
    ...(operation === undefined ? {} : { operation }),
  };
  return callsUnderWay.run(call, () => work(call));
};

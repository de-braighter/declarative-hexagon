import { AsyncLocalStorage } from "node:async_hooks";
import { randomUUID } from "node:crypto";
import type { Offer } from "@de-braighter/hexagon-flow";

/** A request or a message that the application works on. What it causes meanwhile carries its id. */
export interface CallUnderWay {
  readonly id: string;
  /** The path as the contract writes it, such as /loans/{id}, once it is found there. */
  path?: string;
  /** The operation that it has reached, whichever door it came by, and the status that this one ended with. */
  reached?: { readonly offer: Offer; readonly status: number };
}

const callsUnderWay = new AsyncLocalStorage<CallUnderWay>();

/** The call that the program works on at this moment, or undefined outside of every call, such as at the start. */
export const callUnderWay = (): CallUnderWay | undefined => callsUnderWay.getStore();

/** Does the work as a call of its own. */
export const asCall = <Result>(work: (call: CallUnderWay) => Promise<Result>): Promise<Result> => {
  const call: CallUnderWay = { id: randomUUID() };
  return callsUnderWay.run(call, () => work(call));
};

import type { JsonObject } from "@de-braighter/hexagon-core";
import { type Delivery, DONE, type Subscription } from "../src/broker.ts";

export const deliveryOf = (channel: string, payload: JsonObject = {}): Delivery => ({
  id: crypto.randomUUID(),
  channel,
  payload,
  attempt: 1,
});

/** A subscription whose receiver handles every message by this work. */
export const subscriptionOf = (
  channel: string,
  work: (payload: JsonObject) => Promise<void>,
): Subscription => ({
  name: channel,
  channel,
  receive: async ({ payload }) => {
    await work(payload);
    return DONE;
  },
});

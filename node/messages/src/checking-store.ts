import { type JsonObject, Operations, type Resource } from "@de-braighter/hexagon-core";
import { callOf, type IdCall, type ItemCall, type Store } from "@de-braighter/hexagon-flow";
import type { Messaging } from "./broker.ts";
import { messageCheckOf } from "./send.ts";

/**
 * The store of a resource that sends, with the message of each write checked before the store writes: the item it
 * writes, or for a delete the item it removes. A message that would break its channel then stores nothing, and the
 * answer that refuses it stays true. The check after the write remains for what the store sets itself.
 */
export const checkingStoreOf = (resource: Resource, store: Store, messaging: Messaging): Store => {
  const checkAt = messageCheckOf(resource, messaging);
  return {
    ...store,
    create: async (call: ItemCall) => {
      checkAt(call.operation)?.(call.input);
      await store.create(call);
    },
    update: async (call: ItemCall) => {
      checkAt(call.operation)?.(call.input);
      await store.update(call);
    },
    delete: async (call: IdCall) => {
      const check = checkAt(call.operation);
      if (check !== undefined) {
        const stored = await storedOf(store, call.input);
        if (stored !== undefined) {
          check(stored);
        }
      }
      await store.delete(call);
    },
  };
};

const storedOf = async (store: Store, id: string): Promise<JsonObject | undefined> => {
  const read: IdCall = callOf(Operations.read, id);
  await store.read(read);
  return read.output;
};

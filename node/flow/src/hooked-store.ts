import { Layer, type Resource } from "@de-braighter/hexagon-core";
import { checkApproval } from "./approval.ts";
import type { Ask } from "./asked.ts";
import type { Call, IdCall, ItemCall, ListCall } from "./call.ts";
import type { Hooks } from "./hooks.ts";
import { isSeenBy, ownerOf } from "./owned.ts";
import type { Person } from "./person.ts";
import type { Snapshot, Store } from "./store.ts";

/**
 * The store as the use cases of one resource call it, with their own calls. It runs the hooks of the driven layer
 * around each operation, also around the reads before a write, and lets only what the rules have approved through to
 * the port, and no item of somebody else to a person who sees only the own ones. A call ends here: the store gets the values that it needs, and its answer goes back into the call.
 */
export interface HookedStore {
  list(call: ListCall): Promise<void>;
  create(call: ItemCall): Promise<void>;
  /** The output is the item, or absent if there is none. */
  read(call: IdCall): Promise<void>;
  /** The output is the item as it was updated, or absent if there is none. */
  update(call: ItemCall): Promise<void>;
  delete(call: IdCall): Promise<void>;
  /** The snapshot for the person of the call that asks for it. */
  snapshotOf(id: string, person: Person | undefined): Promise<Snapshot | undefined>;
  readonly ask?: Ask;
}

export const hookedStoreOf = (resource: Resource, store: Store, hooks: Hooks): HookedStore => {
  const withHooks =
    <Kept extends Call<unknown, unknown>>(work: (call: Kept) => Promise<void>) =>
    async (call: Kept): Promise<void> => {
      await hooks.run(Layer.driven, true, call);
      await work(call);
      await hooks.run(Layer.driven, false, call);
    };
  return {
    list: withHooks(async (call: ListCall) => {
      const owner = ownerOf(resource, call.person);
      const query = {
        ...call.input,
        ...(owner === undefined ? {} : { owner }),
        ...(call.unseen === undefined ? {} : { unseen: call.unseen }),
      };
      call.output = await store.list(query, call.person);
    }),
    create: withHooks(async (call: ItemCall) => {
      checkApproval(resource, call);
      call.output = await store.create(call.input, call.person, call.asked);
    }),
    read: withHooks((call: IdCall) => readInto(resource, call, store)),
    update: withHooks((call: ItemCall) => {
      checkApproval(resource, call);
      return updateFrom(call, store);
    }),
    delete: withHooks((call: IdCall) => store.delete(call.input, call.expected, call.person)),
    snapshotOf: async (id, person) => {
      const found = await store.snapshotOf(id, person);
      return found !== undefined && isSeenBy(resource, found.item, person) ? found : undefined;
    },
    ...(store.ask === undefined ? {} : { ask: store.ask }),
  };
};

const readInto = async (resource: Resource, call: IdCall, store: Store): Promise<void> => {
  const found = await store.read(call.input, call.person);
  if (found === undefined || !isSeenBy(resource, found.item, call.person)) {
    return;
  }
  call.output = found.item;
  if (found.revision !== undefined) {
    call.revision = found.revision;
  }
};

const updateFrom = async (call: ItemCall, store: Store): Promise<void> => {
  const { expected, unchanged, stored, person, asked, action } = call;
  const condition = { expected, unchanged, revision: stored?.revision, asked, action };
  const updated = await store.update(call.input, condition, person);
  if (updated !== undefined) {
    call.output = updated;
  }
};

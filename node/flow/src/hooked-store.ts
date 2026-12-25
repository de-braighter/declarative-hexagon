import { Layer } from "@de-braighter/hexagon-core";
import type { Call } from "./call.ts";
import type { Hooks } from "./hooks.ts";
import type { Store } from "./part.ts";

/**
 * The store with the hooks of the driven layer around each of its operations, as Java's Part.handle runs them:
 * also around the reads that a use case makes before it writes.
 */
export const hookedStoreOf = (store: Store, hooks: Hooks): Store => {
  const runWithHooks =
    <Kept extends Call<unknown, unknown>>(work: (call: Kept) => Promise<void>) =>
    async (call: Kept): Promise<void> => {
      await hooks.run(Layer.driven, true, call);
      await work(call);
      await hooks.run(Layer.driven, false, call);
    };
  return {
    list: runWithHooks((call) => store.list(call)),
    create: runWithHooks((call) => store.create(call)),
    read: runWithHooks((call) => store.read(call)),
    update: runWithHooks((call) => store.update(call)),
    delete: runWithHooks((call) => store.delete(call)),
    snapshotOf: (id) => store.snapshotOf(id),
  };
};

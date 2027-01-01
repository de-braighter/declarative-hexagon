import type { Resource } from "@de-braighter/hexagon-core";
import { actionUseCaseOf } from "./actions.ts";
import { crudOf } from "./crud.ts";
import { hookedStoreOf } from "./hooked-store.ts";
import { hooksOf, NO_HOOKS_BY_NAME } from "./hooks.ts";
import { NO_OUT_EVENTS, type OutEvents } from "./out-events.ts";
import type { Store } from "./store.ts";
import { actionsTogetherOf } from "./together.ts";
import type { UseCases } from "./use-case-port.ts";

/**
 * The use cases of a resource over its two driven ports, the store and the events it announces: CRUD and its
 * actions, with the hooks that the weave file names, each a rule or the handwritten code of that name.
 * @param isOwnStore whether the store is one of the program, which may add values of its own to an item, so that an
 *   action answers what it has stored. A store of the start adds none
 */
export const useCasesOf = (
  resource: Resource,
  driven: Store,
  hooksByName = NO_HOOKS_BY_NAME,
  outEvents: OutEvents = NO_OUT_EVENTS,
  isOwnStore = false,
): UseCases => {
  const hooks = hooksOf(resource, hooksByName, driven.ask);
  const store = hookedStoreOf(resource, driven, hooks);
  const crud = crudOf(resource, store, hooks, outEvents);
  if (resource.actions.size === 0) {
    return crud;
  }
  const act = actionUseCaseOf({ resource, driven: store, outEvents, isOwnStore }, hooks);
  return { ...crud, act, actTogether: actionsTogetherOf({ resource, driven, outEvents, act }) };
};

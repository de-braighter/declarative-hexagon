import type { Resource } from "@de-braighter/hexagon-core";
import { actionUseCaseOf } from "./actions.ts";
import { approvingStoreOf } from "./approving-store.ts";
import { crudOf } from "./crud.ts";
import { hookedStoreOf } from "./hooked-store.ts";
import { hooksOf, NO_HOOKS, NO_HOOKS_BY_NAME } from "./hooks.ts";
import type { Part, Store } from "./part.ts";

/**
 * The use cases of a resource over its store: CRUD and its actions, with the hooks that the weave file names
 * in the use case and in the store, each a rule or the handwritten code of that name.
 */
export const useCasesOf = (resource: Resource, driven: Store, hooksByName = NO_HOOKS_BY_NAME): Part => {
  const hooks = hooksOf(resource, hooksByName);
  const approving = approvingStoreOf(resource, driven);
  const store = hooks === NO_HOOKS ? approving : hookedStoreOf(approving, hooks);
  const crud = crudOf(resource, store, hooks);
  return resource.actions.size === 0 ? crud : { ...crud, act: actionUseCaseOf(resource, store, hooks) };
};

import type { Resource } from "@de-braighter/hexagon-core";
import { actionUseCaseOf } from "./actions.ts";
import { crudOf } from "./crud.ts";
import { hookedStoreOf } from "./hooked-store.ts";
import { type Hook, hooksOf, NO_HOOKS } from "./hooks.ts";
import type { Part, Store } from "./part.ts";

const NO_CODE: ReadonlyMap<string, Hook> = new Map();

/**
 * The use cases of a resource over its store: CRUD and its actions, with the hooks that the weave file names
 * in the use case and in the store, each a rule or the handwritten code of that name.
 */
export const useCasesOf = (resource: Resource, driven: Store, codeByName = NO_CODE): Part => {
  const hooks = hooksOf(resource, codeByName);
  const store = hooks === NO_HOOKS ? driven : hookedStoreOf(driven, hooks);
  const crud = crudOf(resource, store, hooks);
  return resource.actions.size === 0 ? crud : { ...crud, act: actionUseCaseOf(resource, store, hooks) };
};

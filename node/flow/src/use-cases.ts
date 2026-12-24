import type { Resource } from "@de-braighter/hexagon-core";
import { actionUseCaseOf } from "./actions.ts";
import { crudOf } from "./crud.ts";
import type { Part, Store } from "./part.ts";
import { ruleChecksOf } from "./rule-checks.ts";

/** The use cases of a resource over its store: CRUD with the rules of its hooks, and its actions beside them. */
export const useCasesOf = (resource: Resource, driven: Store): Part => {
  const crud = crudOf(resource, driven, ruleChecksOf(resource));
  return resource.actions.size === 0 ? crud : { ...crud, act: actionUseCaseOf(resource, driven) };
};

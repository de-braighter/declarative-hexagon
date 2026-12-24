import {
  hookPointOf,
  type JsonObject,
  Layer,
  Operations,
  type Resource,
  type RuleBinding,
  RuleRejection,
} from "@de-braighter/hexagon-core";
import type { ItemCall } from "./call.ts";
import type { WriteChecks } from "./crud.ts";
import { Problem } from "./problem.ts";
import { HttpStatus } from "./status.ts";

/** The operations before which this build asks a rule: the writes of CRUD, whose proposal the rule looks at. */
const CHECKED_OPERATIONS: readonly string[] = [Operations.create.name, Operations.update.name];

/**
 * Whether this build asks the rule that a hook names, as Java's weaver does: in the use case, before a create or
 * an update, with nothing but the proposal, without outputs of its own and without an archive of its decisions.
 */
export const isRuleCheck = (resource: Resource, key: string, name: string): boolean => {
  const point = hookPointOf(key);
  const binding = resource.ruleBindings.get(name);
  return (
    point !== undefined &&
    binding !== undefined &&
    point.layer === Layer.usecase &&
    point.isBefore &&
    CHECKED_OPERATIONS.includes(point.operation.name) &&
    !binding.usesStored &&
    !binding.isArchived &&
    binding.outputs.size === 0
  );
};

/** The rules that the hooks of a resource name before its writes, as checks of its use cases. */
export const ruleChecksOf = (resource: Resource): WriteChecks => {
  const bindingsByOperation = new Map<string, RuleBinding>();
  for (const [key, name] of resource.hookNames) {
    addRuleCheck(bindingsByOperation, resource, key, name);
  }
  const checkOf = (operation: string) => (call: ItemCall) => {
    const binding = bindingsByOperation.get(operation);
    if (binding !== undefined) {
      judge(binding, call.input);
    }
  };
  return { create: checkOf(Operations.create.name), update: checkOf(Operations.update.name) };
};

const addRuleCheck = (
  bindingsByOperation: Map<string, RuleBinding>,
  resource: Resource,
  key: string,
  name: string,
): void => {
  const point = hookPointOf(key);
  const binding = resource.ruleBindings.get(name);
  if (point !== undefined && binding !== undefined && isRuleCheck(resource, key, name)) {
    bindingsByOperation.set(point.operation.name, binding);
  }
};

/** A rule that says no ends the call with 422, and names each property it is about, as Java's Problem does. */
const judge = (binding: RuleBinding, proposed: JsonObject): void => {
  try {
    binding.judge({ proposed });
  } catch (failure) {
    if (failure instanceof RuleRejection) {
      const errors = failure.properties.map((property) => ({ property, message: failure.message }));
      throw new Problem(HttpStatus.unprocessableContent, failure.message, errors);
    }
    throw failure;
  }
};

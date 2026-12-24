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
import type { Part } from "./part.ts";
import { Problem } from "./problem.ts";
import { HttpStatus } from "./status.ts";

/** The operations before which this build asks a rule: the writes of CRUD, whose proposal the rule looks at. */
const CHECKED_OPERATIONS: readonly string[] = [Operations.create.name, Operations.update.name];

/**
 * Whether this build asks the rule that a hook names, as Java's weaver does: in the use case, before a create or
 * an update, with nothing but the proposal and without outputs of its own.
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
    binding.outputs.size === 0
  );
};

/** The use cases with the rules of their hooks asked before each write that names one. */
export const withRuleChecks = (resource: Resource, useCases: Part): Part => {
  const bindingsByOperation = new Map<string, RuleBinding>();
  for (const [key, name] of resource.hookNames) {
    const binding = resource.ruleBindings.get(name);
    const point = hookPointOf(key);
    if (binding !== undefined && point !== undefined && isRuleCheck(resource, key, name)) {
      bindingsByOperation.set(point.operation.name, binding);
    }
  }
  const checkOf = (operation: string) => (call: ItemCall) => {
    const binding = bindingsByOperation.get(operation);
    if (binding !== undefined) {
      judge(binding, call.input);
    }
  };
  const checkCreate = checkOf(Operations.create.name);
  const checkUpdate = checkOf(Operations.update.name);
  return {
    ...useCases,
    create: (call: ItemCall) => {
      checkCreate(call);
      return useCases.create(call);
    },
    update: (call: ItemCall) => {
      checkUpdate(call);
      return useCases.update(call);
    },
  };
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

import {
  hookPointOf,
  type JsonObject,
  Layer,
  Operations,
  type Resource,
  type RuleBinding,
  RuleRejection,
} from "@de-braighter/hexagon-core";
import type { Call } from "./call.ts";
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

/** The check that a rule makes of the proposal of a write, as a hook before the use case writes. */
export const ruleCheckOf =
  (binding: RuleBinding) =>
  (call: Call<unknown, unknown>): void => {
    // hooksOf places a rule only where isRuleCheck holds: before a create or an update, whose input is the item.
    judge(binding, call.input as JsonObject);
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

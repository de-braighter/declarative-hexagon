import {
  type HookPoint,
  hookPointOf,
  type JsonObject,
  Layer,
  managedOutputsOf,
  Operations,
  type Resource,
  type RuleBinding,
  type RuleFacts,
  RuleRejection,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { approve } from "./approval.ts";
import { type Ask, type Asked, askedFactsOf } from "./asked.ts";
import type { Call, IdCall, ItemCall } from "./call.ts";
import { Problem } from "./problem.ts";
import { HttpStatus } from "./status.ts";

/** The operations of CRUD before which a rule is asked: the writes, whose proposal it looks at. */
const CHECKED_OPERATIONS: readonly string[] = [Operations.create.name, Operations.update.name];

const isBeforeUseCase = (point: HookPoint | undefined): point is HookPoint =>
  point !== undefined && point.layer === Layer.usecase && point.isBefore;

/**
 * Whether this build asks the rule that a hook names, as Java's weaver does: in the use case, before a create, an
 * update or an action. It keeps no archive yet, so it asks no rule that records its decisions in one.
 */
export const isRuleCheck = (resource: Resource, key: string, name: string): boolean => {
  const point = hookPointOf(key);
  return (
    isBeforeUseCase(point) &&
    (CHECKED_OPERATIONS.includes(point.operation.name) || isRuleOfAction(resource, key)) &&
    resource.ruleBindings.get(name)?.isArchived === false
  );
};

/** Whether a hook stands before an action of the resource in the use case. */
export const isRuleOfAction = (resource: Resource, key: string): boolean => {
  const point = hookPointOf(key);
  return isBeforeUseCase(point) && resource.actions.has(segmentOf(point.operation));
};

/** The check that a rule makes of the proposal of a write, as a hook before the use case writes. */
export const ruleCheckOf =
  (resource: Resource, binding: RuleBinding, ask: Ask | undefined) =>
  async (call: Call<unknown, unknown>): Promise<void> => {
    // hooksOf places a rule only where isRuleCheck holds: before a create or an update, whose input is the item.
    const write = call as ItemCall;
    if (binding.usesStored && write.stored === undefined) {
      throw new Error(`The stored facts needed by rule '${binding.name}' were not supplied`);
    }
    const stored = write.stored === undefined ? {} : { stored: write.stored.item };
    const { facts, asked } = await askedFactsOf(binding, { proposed: write.input, ...stored }, ask);
    const outputs = outputsOf(binding, facts);
    write.asked = [...(write.asked ?? []), ...asked];
    if (binding.usesStored || binding.asks.size > 0 || managedOutputsOf(resource).size > 0) {
      approve(write, binding, outputs);
    }
  };

/**
 * Ends the call if the rule before an action, where the weave file names one, does not allow it for the stored item.
 * @returns what the rule was told of other items
 */
export const judgeAction = async (
  resource: Resource,
  call: IdCall,
  stored: JsonObject,
  ask: Ask | undefined,
): Promise<readonly Asked[]> => {
  const all: Asked[] = [];
  for (const [key, name] of resource.hookNames) {
    const binding = resource.ruleBindings.get(name);
    if (
      binding !== undefined &&
      isRuleOfAction(resource, key) &&
      hookPointOf(key)?.operation.name === call.operation.name
    ) {
      const input = call.arguments === undefined ? {} : { input: call.arguments };
      const { facts, asked } = await askedFactsOf(binding, { stored, ...input }, ask);
      outputsOf(binding, facts);
      all.push(...asked);
    }
  }
  return all;
};

/** What a rule decides: its outputs. A no ends the call with 422 and names each property it is about, as in Java. */
const outputsOf = (binding: RuleBinding, facts: RuleFacts): JsonObject => {
  try {
    return binding.valuesOf(facts);
  } catch (failure) {
    if (failure instanceof RuleRejection) {
      const errors = failure.properties.map((property) => ({ property, message: failure.message }));
      throw new Problem(HttpStatus.unprocessableContent, failure.message, errors);
    }
    throw failure;
  }
};

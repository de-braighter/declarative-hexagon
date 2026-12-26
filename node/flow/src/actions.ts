import {
  type Action,
  type JsonObject,
  Layer,
  managedOutputsOf,
  memberOf,
  Operations,
  objectOfMembers,
  type Resource,
  segmentOf,
  textAt,
} from "@de-braighter/hexagon-core";
import { prepareManagedOutputs } from "./approval.ts";
import { checkBeforeWrite, type IdCall, type ItemCall, innerCallOf } from "./call.ts";
import { withExactMember, withoutMember } from "./exact-member.ts";
import { type Hooks, NO_HOOKS } from "./hooks.ts";
import type { Snapshot, Store } from "./part.ts";
import { conflictProblemOf, notFoundProblemOf } from "./problem.ts";
import { judgeAction } from "./rule-checks.ts";
import { pinRevision, storedOf } from "./stored.ts";

/**
 * The use case of every action of a resource, such as accept: it reads the item, checks its state, moves it to
 * the next state, takes over what the caller gives, and writes it only if nobody has changed it in between.
 */
export const actionUseCaseOf =
  (resource: Resource, driven: Store, hooks: Hooks = NO_HOOKS) =>
  async (call: IdCall): Promise<void> => {
    const name = segmentOf(call.operation);
    const action = resource.actions.get(name);
    // The contract offers only the actions of the weave file, so each action has its entry.
    if (action === undefined || resource.state === undefined) {
      throw new Error(`${resource.path}: the action '${name}' has no entry under actions`);
    }
    await pinRevision(driven, call, call.input);
    await hooks.run(Layer.usecase, true, call);
    const stored = await snapshotForRulesOf(resource, driven, call.input);
    const item = stored?.item ?? (await storedOf(driven, call.input, call));
    const state = textAt(item, resource.state);
    if (!action.from.includes(state)) {
      throw conflictProblemOf(`'${name}' is not allowed in state '${state}'`);
    }
    const basis = basisOf(resource, item);
    judgeAction(resource, call, basis);
    const update: ItemCall = innerCallOf(
      Operations.update,
      nextItemOf(item, resource.state, action, call.arguments),
      call,
    );
    update.unchanged = basis;
    if (call.expected !== undefined) {
      update.expected = call.expected;
    }
    if (stored !== undefined) {
      update.stored = stored;
      prepareManagedOutputs(resource, update);
    }
    checkBeforeWrite(call, update.input);
    await driven.update(update);
    if (update.output === undefined) {
      throw notFoundProblemOf(call.input);
    }
    // With the values of a rule, the store's answer counts, as in Java: a hook after the store may have changed it.
    call.output = stored === undefined ? update.input : update.output;
    await hooks.run(Layer.usecase, false, call);
  };

/** The item with its revision where a rule gives a value of it, since a write then builds on both. */
const snapshotForRulesOf = async (
  resource: Resource,
  driven: Store,
  id: string,
): Promise<Snapshot | undefined> => {
  if (managedOutputsOf(resource).size === 0) {
    return undefined;
  }
  const stored = await driven.snapshotOf(id);
  if (stored === undefined) {
    throw notFoundProblemOf(id);
  }
  return stored;
};

/** What the write builds on: every property of the contract as it was read, null where it had no value, so that the write builds on it. */
const basisOf = (resource: Resource, item: JsonObject): JsonObject =>
  objectOfMembers(
    [...resource.properties.keys()].map((name) => [
      name,
      Object.hasOwn(item, name) ? (item[name] ?? null) : null,
    ]),
    item,
  );

/**
 * The item in the state that the action leads to, with what the caller gives. What is not given is empty
 * afterwards: an older value would look as if it belonged to this action.
 */
const nextItemOf = (
  item: JsonObject,
  state: string,
  action: Action,
  given: JsonObject | undefined,
): JsonObject =>
  [...action.set].reduce(
    (moved, [property, input]) => withGiven(moved, property, given, input),
    withExactMember(item, state, action.to),
  );

/** The item with the value that the caller gives under an input, or without the property if none is given. */
const withGiven = (
  item: JsonObject,
  property: string,
  given: JsonObject | undefined,
  input: string,
): JsonObject => {
  const value = memberOf(given, input);
  return value === undefined || value === null
    ? withoutMember(item, property)
    : withExactMember(item, property, value, { holder: given ?? {}, key: input });
};

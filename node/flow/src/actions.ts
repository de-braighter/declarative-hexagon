import {
  type Action,
  type JsonObject,
  Layer,
  managedOutputsOf,
  memberOf,
  type Operation,
  Operations,
  objectOfMembers,
  type Resource,
  segmentOf,
  textAt,
} from "@de-braighter/hexagon-core";
import { prepareManagedOutputs } from "./approval.ts";
import { callOfRequest, type IdCall, type ItemCall, innerCallOf, outputOf } from "./call.ts";
import { withExactMember, withoutMember } from "./exact-member.ts";
import type { HookedStore } from "./hooked-store.ts";
import type { Hooks } from "./hooks.ts";
import { numberedForCheckOf } from "./numbering.ts";
import type { OutEvents } from "./out-events.ts";
import { conflictProblemOf, notFoundProblemOf } from "./problem.ts";
import { judgeAction } from "./rule-checks.ts";
import type { Snapshot } from "./store.ts";
import { pinRevision, storedOf } from "./stored.ts";
import type { ActRequest } from "./use-case-port.ts";

/** What the actions of a resource work with. */
interface Actions {
  readonly resource: Resource;
  readonly driven: HookedStore;
  readonly outEvents: OutEvents;
  /** Whether the store is one of the program, whose answer counts since it may add values of its own. */
  readonly isOwnStore: boolean;
}

/**
 * The use case of every action of a resource, such as accept: it reads the item, checks its state, moves it to
 * the next state, takes over what the caller gives, and writes it only if nobody has changed it in between. The
 * change is announced once the hooks after it have run.
 */
export const actionUseCaseOf =
  (actions: Actions, hooks: Hooks) =>
  (request: ActRequest): Promise<JsonObject> => {
    const call: IdCall = callOfRequest(request.operation, request.id, request);
    if (request.input !== undefined) {
      call.arguments = request.input;
    }
    return actions.outEvents.announce(call.operation, async () => {
      await pinRevision(actions.driven, call, call.input);
      await hooks.run(Layer.usecase, true, call);
      call.output = await movedItemOf(actions, call);
      await hooks.run(Layer.usecase, false, call);
      return outputOf(call);
    });
  };

/** Moves the item of an action to the next state, and answers it as it is stored now. */
const movedItemOf = async (
  { resource, driven, outEvents, isOwnStore }: Actions,
  call: IdCall,
): Promise<JsonObject> => {
  const { action, state } = transitionOf(resource, call.operation);
  const stored = await snapshotForRulesOf(resource, driven, call);
  const item = stored?.item ?? (await storedOf(driven, call.input, call));
  const stateNow = textAt(item, state);
  if (!action.from.includes(stateNow)) {
    throw conflictProblemOf(`'${segmentOf(call.operation)}' is not allowed in state '${stateNow}'`);
  }
  const basis = basisOf(resource, item);
  const asked = await judgeAction(resource, call, basis, driven.ask);
  const update: ItemCall = innerCallOf(
    Operations.update,
    nextItemOf(item, state, action, call.arguments),
    call,
  );
  update.unchanged = basis;
  update.asked = asked;
  update.action = segmentOf(call.operation);
  if (call.expected !== undefined) {
    update.expected = call.expected;
  }
  if (stored !== undefined) {
    update.stored = stored;
    prepareManagedOutputs(resource, update);
  }
  outEvents.check(call.operation, numberedForCheckOf(resource, update.input));
  await driven.update(update);
  if (update.output === undefined) {
    throw notFoundProblemOf(call.input);
  }
  // With a total, a number or the values of a rule, the store's answer counts, as in Java: a hook after the store may have changed it.
  const isAsGiven = !isOwnStore && resource.totals.size === 0 && resource.numbers.size === 0;
  return stored === undefined && isAsGiven ? update.input : update.output;
};

/** The entry of an action under actions, and the property that holds the state. */
const transitionOf = (resource: Resource, operation: Operation): { action: Action; state: string } => {
  const name = segmentOf(operation);
  const action = resource.actions.get(name);
  // The contract offers only the actions of the weave file, so each action has its entry.
  if (action === undefined || resource.state === undefined) {
    throw new Error(`${resource.path}: the action '${name}' has no entry under actions`);
  }
  return { action, state: resource.state };
};

/** The item with its revision where a rule gives a value of it, since a write then builds on both. */
const snapshotForRulesOf = async (
  resource: Resource,
  driven: HookedStore,
  call: IdCall,
): Promise<Snapshot | undefined> => {
  if (managedOutputsOf(resource).size === 0) {
    return undefined;
  }
  const stored = await driven.snapshotOf(call.input, call.person);
  if (stored === undefined) {
    throw notFoundProblemOf(call.input);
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

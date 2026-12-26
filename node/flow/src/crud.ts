import {
  type Json,
  type JsonObject,
  Layer,
  managedOutputsOf,
  memberOf,
  objectOfMembers,
  type Resource,
  requiresRevision,
  textAt,
} from "@de-braighter/hexagon-core";
import { prepareManagedOutputs, rememberIdentity } from "./approval.ts";
import type { Call, IdCall, ItemCall, ListCall } from "./call.ts";
import { withExactMember } from "./exact-member.ts";
import { type Hooks, NO_HOOKS } from "./hooks.ts";
import { NO_OUT_EVENTS, type OutEvents } from "./out-events.ts";
import type { Part, Store } from "./part.ts";
import { notFoundProblemOf } from "./problem.ts";
import { pinRevision, storedOf } from "./stored.ts";

/**
 * The use cases of CRUD for a resource: they give a new item its id and its first state, and keep what is
 * read-only. The hooks of the use case come where Java's come: after the revision is pinned, before anything is
 * read or changed, and after the work. A change is announced once all of that is done.
 */
export const crudOf = (
  resource: Resource,
  driven: Store,
  hooks: Hooks = NO_HOOKS,
  outEvents: OutEvents = NO_OUT_EVENTS,
): Part => {
  const runWithHooks = async (call: Call<unknown, unknown>, work: () => Promise<void>): Promise<void> => {
    await hooks.run(Layer.usecase, true, call);
    await work();
    await hooks.run(Layer.usecase, false, call);
  };
  const announce = async <Input>(
    call: Call<Input, JsonObject>,
    change: () => Promise<void>,
  ): Promise<void> => {
    await outEvents.announce(call.operation, async () => {
      await change();
      return changedItemOf(call);
    });
  };
  return {
    list: (call: ListCall) => runWithHooks(call, () => driven.list(call)),
    create: (call: ItemCall) =>
      announce(call, () => {
        identifyNew(resource, call);
        return runWithHooks(call, () => createItem(resource, driven, outEvents, call));
      }),
    read: (call: IdCall) => runWithHooks(call, () => readItem(driven, call)),
    update: (call: ItemCall) =>
      announce(call, async () => {
        await pinRevision(driven, call, textAt(call.input, "id"));
        await attachStored(resource, driven, call);
        await runWithHooks(call, () => updateItem(resource, driven, outEvents, call));
      }),
    delete: (call: IdCall) =>
      announce(call, async () => {
        await pinRevision(driven, call, call.input);
        await runWithHooks(call, () => deleteItem(driven, outEvents, call));
      }),
  };
};

/** The item that a change answers, as the hooks after it have left it. */
const changedItemOf = (call: Call<unknown, JsonObject>): JsonObject => {
  if (call.output === undefined) {
    throw new Error(`${call.operation.name}: the change answered no item`);
  }
  return call.output;
};

const createItem = async (
  resource: Resource,
  driven: Store,
  outEvents: OutEvents,
  call: ItemCall,
): Promise<void> => {
  call.input = withFirstState(resource, withId(call.input));
  prepareManagedOutputs(resource, call);
  outEvents.check(call.operation, call.input);
  await driven.create(call);
};

/** A rule that gives a value approves one item, so a new one gets its id before any rule or hook sees it. */
const identifyNew = (resource: Resource, call: ItemCall): void => {
  if (managedOutputsOf(resource).size > 0) {
    call.input = withId(call.input);
    rememberIdentity(call);
  }
};

/** The stored item and its revision in one read, for the rules that read it and the write that builds on it. */
const attachStored = async (resource: Resource, driven: Store, call: ItemCall): Promise<void> => {
  if (!requiresRevision(resource)) {
    return;
  }
  const id = textAt(call.input, "id");
  const stored = await driven.snapshotOf(id);
  if (stored === undefined) {
    throw notFoundProblemOf(id);
  }
  call.stored = stored;
};

const readItem = async (driven: Store, call: IdCall): Promise<void> => {
  await driven.read(call);
  if (call.output === undefined) {
    throw notFoundProblemOf(call.input);
  }
};

const updateItem = async (
  resource: Resource,
  driven: Store,
  outEvents: OutEvents,
  call: ItemCall,
): Promise<void> => {
  const id = textAt(call.input, "id");
  const stored = call.stored?.item ?? (await storedOf(driven, id, call));
  keepReadOnly(resource, call, stored);
  prepareManagedOutputs(resource, call);
  outEvents.check(call.operation, call.input);
  await driven.update(call);
  if (call.output === undefined) {
    throw notFoundProblemOf(id);
  }
};

const deleteItem = async (driven: Store, outEvents: OutEvents, call: IdCall): Promise<void> => {
  const stored = await storedOf(driven, call.input, call);
  outEvents.check(call.operation, stored);
  await driven.delete(call);
  call.output = stored;
};

/** A driving adapter may bring the id along, as a message does. Otherwise the item gets a new one. */
const withId = (item: JsonObject): JsonObject => {
  const id = memberOf(item, "id");
  return id === undefined || id === null ? withExactMember(item, "id", crypto.randomUUID()) : item;
};

/** A new item starts in the state that the contract declares as default. */
const withFirstState = (resource: Resource, item: JsonObject): JsonObject => {
  if (resource.state === undefined) {
    return item;
  }
  const property = resource.properties.get(resource.state);
  const first = memberOf(property, "default") ?? null;
  return isHolder(property)
    ? withExactMember(item, resource.state, first, { holder: property, key: "default" })
    : withExactMember(item, resource.state, first);
};

/**
 * What is read-only, such as the state, is not replaced by an update: it keeps its value. The store writes only
 * if those values are still stored, so that an action in between is not undone.
 */
const keepReadOnly = (resource: Resource, call: ItemCall, stored: JsonObject): void => {
  const kept: (readonly [string, Json])[] = [];
  let item = call.input;
  for (const [name, schema] of resource.properties) {
    if (memberOf(schema, "readOnly") !== true) {
      continue;
    }
    const value = memberOf(stored, name);
    if (value !== undefined) {
      item = withExactMember(item, name, value, { holder: stored, key: name });
    }
    kept.push([name, value ?? null]);
  }
  call.input = item;
  call.unchanged = objectOfMembers(kept, stored);
};

const isHolder = (value: Json | undefined): value is JsonObject =>
  typeof value === "object" && value !== null && !Array.isArray(value);

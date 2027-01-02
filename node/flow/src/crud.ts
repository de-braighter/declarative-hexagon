import {
  asksOthers,
  type Json,
  type JsonObject,
  Layer,
  managedOutputsOf,
  memberOf,
  Operations,
  objectOfMembers,
  type Resource,
  requiresRevision,
  textAt,
} from "@de-braighter/hexagon-core";
import { prepareManagedOutputs, rememberIdentity } from "./approval.ts";
import { type Call, callOfRequest, type IdCall, type ItemCall, type ListCall, outputOf } from "./call.ts";
import { withExactMember } from "./exact-member.ts";
import type { HookedStore } from "./hooked-store.ts";
import type { Hooks } from "./hooks.ts";
import { numberedForCheckOf } from "./numbering.ts";
import type { OutEvents } from "./out-events.ts";
import { keptByOwnerOf, ownedByMakerOf, ownerOf } from "./owned.ts";
import { notFoundProblemOf } from "./problem.ts";
import { pinRevision, storedOf } from "./stored.ts";
import type { UseCases } from "./use-case-port.ts";

/**
 * The use cases of CRUD for a resource: they give a new item its id and its first state, and keep what is
 * read-only. The hooks of the use case come where Java's come: after the revision is pinned, before anything is
 * read or changed, and after the work. A change is announced once all of that is done.
 */
export const crudOf = (
  resource: Resource,
  driven: HookedStore,
  hooks: Hooks,
  outEvents: OutEvents,
): UseCases => {
  const runWithHooks = async <Output>(
    call: Call<unknown, Output>,
    work: () => Promise<void>,
  ): Promise<Output> => {
    await hooks.run(Layer.usecase, true, call);
    await work();
    await hooks.run(Layer.usecase, false, call);
    return outputOf(call);
  };
  return {
    list: ({ parameters, ...request }) => {
      const call: ListCall = callOfRequest(Operations.list, { parameters }, request);
      return runWithHooks(call, () => driven.list(call));
    },
    create: ({ item, ...request }) => {
      const call: ItemCall = callOfRequest(Operations.create, item, request);
      return outEvents.announce(call.operation, () => {
        call.input = ownedByMakerOf(resource, call.input, call.person);
        identifyNew(resource, call);
        return runWithHooks(call, () => createItem(resource, driven, outEvents, call));
      });
    },
    read: async ({ id, ...request }) => {
      const call: IdCall = callOfRequest(Operations.read, id, request);
      const item = await runWithHooks(call, () => readItem(driven, call));
      return { item, revision: call.revision };
    },
    update: ({ item, ...request }) => {
      const call: ItemCall = callOfRequest(Operations.update, item, request);
      return outEvents.announce(call.operation, async () => {
        await pinRevision(driven, call, textAt(call.input, "id"));
        await attachStored(resource, driven, call);
        call.input = keptByOwnerOf(resource, call.input, call.person);
        await keepUnseen(driven, call);
        return runWithHooks(call, () => updateItem(resource, driven, outEvents, call));
      });
    },
    delete: ({ id, ...request }) => {
      const call: IdCall = callOfRequest(Operations.delete, id, request);
      return outEvents.announce(call.operation, async () => {
        await pinRevision(driven, call, call.input);
        return runWithHooks(call, () => deleteItem(driven, outEvents, call));
      });
    },
  };
};

const createItem = async (
  resource: Resource,
  driven: HookedStore,
  outEvents: OutEvents,
  call: ItemCall,
): Promise<void> => {
  call.input = withFirstState(resource, withId(call.input));
  prepareManagedOutputs(resource, call);
  outEvents.check(call.operation, numberedForCheckOf(resource, call.input));
  await driven.create(call);
};

/** A rule that gives a value or asks others approves one item, so a new one gets its id before any rule or hook sees it. */
const identifyNew = (resource: Resource, call: ItemCall): void => {
  if (managedOutputsOf(resource).size > 0 || asksOthers(resource)) {
    call.input = withId(call.input);
    rememberIdentity(call);
  }
};

/** The stored item and its revision in one read, for the rules that read it and the write that builds on it. */
const attachStored = async (resource: Resource, driven: HookedStore, call: ItemCall): Promise<void> => {
  if (!requiresRevision(resource)) {
    return;
  }
  const id = textAt(call.input, "id");
  const stored = await driven.snapshotOf(id, call.person);
  if (stored === undefined) {
    throw notFoundProblemOf(id);
  }
  call.stored = stored;
};

const readItem = async (driven: HookedStore, call: IdCall): Promise<void> => {
  await driven.read(call);
  if (call.output === undefined) {
    throw notFoundProblemOf(call.input);
  }
};

const updateItem = async (
  resource: Resource,
  driven: HookedStore,
  outEvents: OutEvents,
  call: ItemCall,
): Promise<void> => {
  const id = textAt(call.input, "id");
  const stored = call.stored?.item ?? (await storedOf(driven, id, call));
  keepReadOnly(resource, call, stored);
  prepareManagedOutputs(resource, call);
  outEvents.check(call.operation, numberedForCheckOf(resource, call.input));
  await driven.update(call);
  if (call.output === undefined) {
    throw notFoundProblemOf(id);
  }
};

const deleteItem = async (driven: HookedStore, outEvents: OutEvents, call: IdCall): Promise<void> => {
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

/** What the caller does not see stays as it is, and a rule about the item sees it before the write. */
const keepUnseen = async (driven: HookedStore, call: ItemCall): Promise<void> => {
  if (call.unseen === undefined) {
    return;
  }
  const stored = call.stored?.item ?? (await storedOf(driven, textAt(call.input, "id"), call));
  for (const name of call.unseen) {
    const value = memberOf(stored, name);
    if (value !== undefined) {
      call.input = withExactMember(call.input, name, value, { holder: stored, key: name });
    }
  }
};

/**
 * What is read-only, such as the state, is not replaced by an update: it keeps its value. The store writes only
 * if those values are still stored, so that an action in between is not undone. So it is with the owner, where only
 * the owner may write, and with what the caller does not see.
 */
const keepReadOnly = (resource: Resource, call: ItemCall, stored: JsonObject): void => {
  const kept: (readonly [string, Json])[] = [];
  const owner = ownerOf(resource, call.person);
  let item = call.input;
  for (const [name, schema] of resource.properties) {
    const value = memberOf(stored, name);
    if (memberOf(schema, "readOnly") !== true && call.unseen?.includes(name) !== true) {
      if (name === owner?.property) {
        kept.push([name, value ?? null]);
      }
      continue;
    }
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

import {
  type Json,
  type JsonObject,
  memberOf,
  Operations,
  objectOfMembers,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import { type Call, callOf, type IdCall, type ItemCall, type ListCall } from "./call.ts";
import { withExactMember } from "./exact-member.ts";
import type { Part, Store } from "./part.ts";
import { changedProblemOf, notFoundProblemOf } from "./problem.ts";
import { isAccepted, onlyTagsOf } from "./tags.ts";

/** The use cases of CRUD for a resource: they give a new item its id and its first state, and keep what is read-only. */
export const crudOf = (resource: Resource, driven: Store): Part => {
  return {
    list: (call: ListCall) => driven.list(call),
    create: async (call: ItemCall) => {
      call.input = withFirstState(resource, withId(call.input));
      await driven.create(call);
    },
    read: async (call: IdCall) => {
      await driven.read(call);
      if (call.output === undefined) {
        throw notFoundProblemOf(call.input);
      }
    },
    update: async (call: ItemCall) => {
      const id = textAt(call.input, "id");
      await pinRevision(driven, call, id);
      const stored = await storedOf(driven, id);
      keepReadOnly(resource, call, stored);
      await driven.update(call);
      if (call.output === undefined) {
        throw notFoundProblemOf(id);
      }
    },
    delete: async (call: IdCall) => {
      await pinRevision(driven, call, call.input);
      const stored = await storedOf(driven, call.input);
      await driven.delete(call);
      call.output = stored;
    },
  };
};

/** The item that the store holds under an id; there is none, the call ends with 404. */
const storedOf = async (driven: Store, id: string): Promise<JsonObject> => {
  const read: IdCall = callOf(Operations.read, id);
  await driven.read(read);
  if (read.output === undefined) {
    throw notFoundProblemOf(id);
  }
  return read.output;
};

/**
 * Ends the call if the caller knows only an old version of the item. From here on the call stands for this one
 * version, also if the caller accepts any, so what is read next and what is written belong together.
 */
const pinRevision = async (driven: Store, call: Call<unknown, unknown>, id: string): Promise<void> => {
  if (call.expected === undefined) {
    return;
  }
  const snapshot = await driven.snapshotOf(id);
  if (snapshot === undefined) {
    throw notFoundProblemOf(id);
  }
  if (!isAccepted(call.expected, snapshot.revision)) {
    throw changedProblemOf();
  }
  call.expected = onlyTagsOf(snapshot.revision);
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

import {
  type Json,
  type JsonObject,
  memberOf,
  objectOfMembers,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import { checkBeforeWrite, type IdCall, type ItemCall, type ListCall } from "./call.ts";
import { withExactMember } from "./exact-member.ts";
import type { Part, Store } from "./part.ts";
import { notFoundProblemOf } from "./problem.ts";
import { pinRevision, storedOf } from "./stored.ts";

/** What the use cases ask before they write a proposal: the hooks of the weave file, such as a rule. */
export interface WriteChecks {
  readonly create: (call: ItemCall) => void;
  readonly update: (call: ItemCall) => void;
}

const NO_CHECKS: WriteChecks = { create: () => undefined, update: () => undefined };

/**
 * The use cases of CRUD for a resource: they give a new item its id and its first state, and keep what is
 * read-only. The checks come where Java's hooks before the use case come: after the revision is pinned, before
 * anything is read or changed.
 */
export const crudOf = (resource: Resource, driven: Store, checks: WriteChecks = NO_CHECKS): Part => {
  return {
    list: (call: ListCall) => driven.list(call),
    create: async (call: ItemCall) => {
      checks.create(call);
      call.input = withFirstState(resource, withId(call.input));
      checkBeforeWrite(call, call.input);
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
      checks.update(call);
      const stored = await storedOf(driven, id);
      keepReadOnly(resource, call, stored);
      checkBeforeWrite(call, call.input);
      await driven.update(call);
      if (call.output === undefined) {
        throw notFoundProblemOf(id);
      }
    },
    delete: async (call: IdCall) => {
      await pinRevision(driven, call, call.input);
      const stored = await storedOf(driven, call.input);
      checkBeforeWrite(call, stored);
      await driven.delete(call);
      call.output = stored;
    },
  };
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

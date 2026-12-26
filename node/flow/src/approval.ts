import {
  type Json,
  type JsonObject,
  managedOutputsOf,
  memberOf,
  Operations,
  objectOfMembers,
  type Resource,
  type RuleBinding,
} from "@de-braighter/hexagon-core";
import type { ItemCall } from "./call.ts";
import { textOfJson } from "./exact-json.ts";
import { withExactMember, withoutMember } from "./exact-member.ts";
import { conflictProblemOf } from "./problem.ts";

/** What the rules have approved of a write, as Java's Call keeps it: nobody may change it on the way to the store. */
export interface Approval {
  /** The approved facts by their property, each as the JSON text of its member, or null where there is no value. */
  readonly factsByProperty: Map<string, string | null>;
  /** The id of the item, which the use case gives back to an item whose id a hook has changed before. */
  id?: Json;
  /** The values that the last rule has given its outputs. */
  outputs?: JsonObject;
}

const ID = "id";

const approvalOf = (call: ItemCall): Approval => {
  call.approval ??= { factsByProperty: new Map() };
  return call.approval;
};

/** A fact as the JSON text of its member, where 2.0 and 2 are one number, as Java compares them. A null and no value are one. */
const factOf = (item: JsonObject, property: string): string | null => {
  const value = memberOf(item, property);
  return value === undefined || value === null
    ? null
    : textOfJson(objectOfMembers([[property, value]], item));
};

/** The first look at a fact counts: what a hook changes afterwards is no longer what was approved. */
const keepFact = ({ factsByProperty }: Approval, item: JsonObject, property: string): void => {
  if (!factsByProperty.has(property)) {
    factsByProperty.set(property, factOf(item, property));
  }
};

/** Keeps the id that the use case has given, before a hook of a write runs. */
export const rememberIdentity = (call: ItemCall): void => {
  const approval = approvalOf(call);
  if (approval.factsByProperty.has(ID)) {
    return;
  }
  const item = call.stored?.item ?? call.input;
  keepFact(approval, item, ID);
  const id = memberOf(item, ID);
  if (id !== undefined) {
    approval.id = id;
  }
};

/** Keeps what a rule has read of the proposal, and what it has given. */
export const approve = (call: ItemCall, binding: RuleBinding, outputs: JsonObject): void => {
  rememberIdentity(call);
  const approval = approvalOf(call);
  for (const property of binding.proposedProperties) {
    keepFact(approval, call.input, property);
  }
  approval.outputs = outputs;
};

/** Sets each value that belongs to a rule: the one it has given for this write, else the stored one, else none. */
export const prepareManagedOutputs = (resource: Resource, call: ItemCall): void => {
  const managed = managedOutputsOf(resource);
  if (managed.size === 0) {
    return;
  }
  if (call.operation.name === Operations.update.name && call.stored === undefined) {
    throw new Error("Managed values require a stored snapshot for updates");
  }
  rememberIdentity(call);
  const approval = approvalOf(call);
  let item = approval.id === undefined ? call.input : withExactMember(call.input, ID, approval.id);
  for (const name of managed) {
    item = withManaged(item, name, sourceOf(approval, call, name));
    keepFact(approval, item, name);
  }
  call.input = item;
};

const sourceOf = ({ outputs }: Approval, call: ItemCall, name: string): JsonObject | undefined =>
  outputs !== undefined && Object.hasOwn(outputs, name) ? outputs : call.stored?.item;

const withManaged = (item: JsonObject, name: string, source: JsonObject | undefined): JsonObject => {
  const value: Json | undefined = memberOf(source, name);
  return source === undefined || value === undefined || value === null
    ? withoutMember(item, name)
    : withExactMember(item, name, value, { holder: source, key: name });
};

/** Ends the write if a hook has changed what a rule has approved, or if nobody has looked at it at all. */
export const checkApproval = (resource: Resource, call: ItemCall): void => {
  const managed = [...managedOutputsOf(resource)];
  const facts = call.approval?.factsByProperty ?? new Map<string, string | null>();
  if (call.stored !== undefined && facts.size === 0) {
    throw new Error("Stored facts were not approved");
  }
  const isUpdateOfUnknown = call.operation.name === Operations.update.name && call.stored === undefined;
  const isPrepared = facts.has(ID) && managed.every((name) => facts.has(name)) && !isUpdateOfUnknown;
  if (managed.length > 0 && !isPrepared) {
    throw new Error("Managed values were not prepared for this write");
  }
  for (const [property, fact] of facts) {
    if (factOf(call.input, property) !== fact) {
      throw conflictProblemOf("An approved value changed before the write");
    }
  }
};

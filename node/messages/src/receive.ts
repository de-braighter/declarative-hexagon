import {
  type Channel,
  isTrueAt,
  type JsonObject,
  type Operation,
  Operations,
  operationNamed,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import { callOf, type IdCall, type ItemCall, type Part } from "@de-braighter/hexagon-flow";
import { DONE, type Messaging, type Receiver } from "./broker.ts";
import { copyOf, onlyMembersOf, payloadCheckOf } from "./payload.ts";
import { type Handling, receiveOnceOf } from "./receive-once.ts";

/** The operations that a received message may call, by the word of the weave file. */
const Received = { create: "create", update: "update", delete: "delete" } as const;

/**
 * The driving adapter of messages: every message on a channel that the resource receives becomes a call of its use
 * cases, once its payload keeps to the channel's schema. For create and update the payload is the item, as far as
 * the resource knows its properties; for delete and for an action the payload names the item by its id.
 */
export const receiveMessages = (resource: Resource, useCases: Part, messaging: Messaging): void => {
  for (const [address, operation] of resource.receive) {
    const check = payloadCheckOf(address, channelAt(messaging.channels, address), messaging.schemaCheckOf);
    const receiver = `${resource.path} ${operation}`;
    const handling = { receiver, check, call: callerOf(resource, useCases, operation) };
    messaging.broker.subscribe({
      name: [messaging.part, receiver, address].join(" ").trim(),
      channel: address,
      receive:
        messaging.post === undefined ? receiveAtOnceOf(handling) : receiveOnceOf(handling, messaging.post),
    });
  }
};

/** A receiver whose items live in memory, and its messages with them: what it cannot handle, it throws. */
const receiveAtOnceOf =
  ({ check, call }: Handling): Receiver =>
  async ({ payload }) => {
    check(payload);
    await call(payload);
    return DONE;
  };

type Caller = (payload: JsonObject) => Promise<void>;

const callerOf = (resource: Resource, useCases: Part, operation: string): Caller => {
  if (operation === Received.create) {
    return (payload) => useCases.create(itemCallOf(Operations.create, knownOf(resource, payload)));
  }
  if (operation === Received.update) {
    return (payload) => useCases.update(itemCallOf(Operations.update, knownOf(resource, payload)));
  }
  if (operation === Received.delete) {
    return (payload) => useCases.delete(idCallOf(textAt(payload, "id")));
  }
  return (payload) => actOf(resource, useCases)(callOf(operationNamed(operation), textAt(payload, "id")));
};

/** An action, which names the item by its id, as for a delete. */
const actOf = (resource: Resource, useCases: Part): ((call: IdCall) => Promise<void>) => {
  const act = useCases.act;
  // The declarations let a message name only an operation that the resource has.
  if (act === undefined) {
    throw new Error(`${resource.path}: the use cases offer no actions`);
  }
  return act;
};

const itemCallOf = (operation: Operation, item: JsonObject): ItemCall => callOf(operation, item);

const idCallOf = (id: string): IdCall => callOf(Operations.delete, id);

/** What the resource knows of a payload: its own properties, and of the read-only ones only the id. */
const knownOf = (resource: Resource, payload: JsonObject): JsonObject =>
  onlyMembersOf(copyOf(payload), (name) => name === "id" || isWritable(resource, name));

const isWritable = (resource: Resource, name: string): boolean => {
  const schema = resource.properties.get(name);
  // Jackson's asBoolean decides it, so the text "true" counts too.
  return schema !== undefined && !isTrueAt(schema, "readOnly");
};

/** The channel at an address, which the declarations have checked to be there. */
export const channelAt = (channels: ReadonlyMap<string, Channel>, address: string): Channel => {
  const channel = channels.get(address);
  if (channel === undefined) {
    throw new Error(`The AsyncAPI contract has no channel ${address}`);
  }
  return channel;
};

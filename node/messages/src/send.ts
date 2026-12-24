import type { JsonObject, Operation, Resource } from "@de-braighter/hexagon-core";
import type { Call, IdCall, ItemCall, ListCall, Part } from "@de-braighter/hexagon-flow";
import type { Messaging } from "./broker.ts";
import { copyOf, namedPropertiesOf, onlyMembersOf, payloadCheckOf } from "./payload.ts";
import { channelAt } from "./receive.ts";

/** What sends the output of one call on its channel. */
type Sender = (call: Call<unknown, JsonObject>) => Promise<void>;

/**
 * The driven adapter of messages, as a step after the use cases: once an operation that the resource sends on has
 * stored its change, its output goes out on the channel. The message carries what its schema names, which may be
 * less than the item, and must keep to that schema; a message that breaks it ends the call with a problem.
 */
export const sendingOf = (resource: Resource, useCases: Part, messaging: Messaging): Part => {
  const senderAt = senderByOperationOf(resource, messaging);
  const after =
    (operation: Operation) =>
    async <Input>(call: Call<Input, JsonObject>): Promise<void> => {
      await senderAt(operation)?.(call);
    };
  return {
    list: (call: ListCall) => useCases.list(call),
    create: async (call: ItemCall) => {
      await useCases.create(call);
      await after(call.operation)(call);
    },
    read: (call: IdCall) => useCases.read(call),
    update: async (call: ItemCall) => {
      await useCases.update(call);
      await after(call.operation)(call);
    },
    delete: async (call: IdCall) => {
      await useCases.delete(call);
      await after(call.operation)(call);
    },
  };
};

/** The message of one channel: the payload of an item, and the check that refuses a payload that breaks it. */
interface Message {
  readonly address: string;
  payloadOf(item: JsonObject): JsonObject;
  check(payload: JsonObject): void;
}

/** The message that an operation sends, if it sends one, by the operation. */
const messageByOperationOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => Message | undefined) => {
  const messagesByOperation = new Map<string, Message>();
  for (const [operation, address] of resource.send) {
    messagesByOperation.set(operation.toLowerCase(), messageOf(address, messaging));
  }
  return (operation) => messagesByOperation.get(operation.name.toLowerCase());
};

const messageOf = (address: string, messaging: Messaging): Message => {
  const channel = channelAt(messaging.channels, address);
  const namedProperties = namedPropertiesOf(channel);
  return {
    address,
    // The message carries what its schema names, which may be less than the item.
    payloadOf: (item) =>
      namedProperties.size === 0
        ? copyOf(item)
        : onlyMembersOf(copyOf(item), (name) => namedProperties.has(name)),
    check: payloadCheckOf(address, channel, messaging.schemaCheckOf),
  };
};

/** The check of the message that an operation would send for an item, by the operation; none if it sends none. */
export const messageCheckOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => ((item: JsonObject) => void) | undefined) => {
  const messageAt = messageByOperationOf(resource, messaging);
  return (operation) => {
    const message = messageAt(operation);
    return message === undefined ? undefined : (item) => message.check(message.payloadOf(item));
  };
};

const senderByOperationOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => Sender | undefined) => {
  const messageAt = messageByOperationOf(resource, messaging);
  return (operation) => {
    const message = messageAt(operation);
    return message === undefined ? undefined : senderOf(message, messaging);
  };
};

const senderOf =
  (message: Message, messaging: Messaging): Sender =>
  async (call) => {
    // The use cases answer every operation that sends with its item, as Java's do; without one, Java fails too.
    if (call.output === undefined) {
      throw new Error(`${message.address}: the operation answered no item to send`);
    }
    const payload = message.payloadOf(call.output);
    // Checked before the write too; this check sees what the store has set itself.
    message.check(payload);
    await messaging.broker.publish(message.address, payload);
  };

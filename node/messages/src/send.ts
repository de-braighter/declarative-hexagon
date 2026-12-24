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

const senderByOperationOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => Sender | undefined) => {
  const sendersByOperation = new Map<string, Sender>();
  for (const [operation, address] of resource.send) {
    sendersByOperation.set(operation.toLowerCase(), senderOf(address, messaging));
  }
  return (operation) => sendersByOperation.get(operation.name.toLowerCase());
};

const senderOf = (address: string, messaging: Messaging): Sender => {
  const channel = channelAt(messaging.channels, address);
  const check = payloadCheckOf(address, channel, messaging.schemaCheckOf);
  const namedProperties = namedPropertiesOf(channel);
  return async (call) => {
    // The use cases answer every operation that sends with its item, as Java's do; without one, Java fails too.
    if (call.output === undefined) {
      throw new Error(`${address}: the operation answered no item to send`);
    }
    const item = copyOf(call.output);
    const payload =
      namedProperties.size === 0 ? item : onlyMembersOf(item, (name) => namedProperties.has(name));
    check(payload);
    await messaging.broker.publish(address, payload);
  };
};

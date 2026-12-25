import type { JsonObject, Operation, Resource } from "@de-braighter/hexagon-core";
import {
  addCheckBeforeWrite,
  type Call,
  type IdCall,
  type ItemCall,
  type ListCall,
  type Part,
} from "@de-braighter/hexagon-flow";
import type { Messaging } from "./broker.ts";
import { copyOf, namedPropertiesOf, onlyMembersOf, payloadCheckOf } from "./payload.ts";
import { channelAt } from "./receive.ts";

/**
 * The driven adapter of messages, as a step around the use cases: an operation that the resource sends on checks
 * its message before the store writes, from the item it is about to write, and sends it once the change is stored.
 * The message carries what its schema names, which may be less than the item, and must keep to that schema; a
 * message that breaks it ends the call with a problem, and nothing is stored (#105).
 */
export const sendingOf = (resource: Resource, useCases: Part, messaging: Messaging): Part => {
  const messageAt = messageByOperationOf(resource, messaging);
  const withMessage =
    <Input>(handle: (call: Call<Input, JsonObject>) => Promise<void>) =>
    async (call: Call<Input, JsonObject>): Promise<void> => {
      const message = messageAt(call.operation);
      if (message === undefined) {
        return handle(call);
      }
      addCheckBeforeWrite(call, (item) => message.check(message.payloadOf(item)));
      await handle(call);
      await sendOutput(message, messaging, call);
    };
  const act = useCases.act;
  return {
    list: (call: ListCall) => useCases.list(call),
    create: withMessage((call: ItemCall) => useCases.create(call)),
    read: (call: IdCall) => useCases.read(call),
    update: withMessage((call: ItemCall) => useCases.update(call)),
    delete: withMessage((call: IdCall) => useCases.delete(call)),
    ...(act === undefined ? {} : { act: withMessage((call: IdCall) => act(call)) }),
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
    messagesByOperation.set(operation, messageOf(address, messaging));
  }
  // The declarations key each channel by the operation's name, as Java keys it by the operation: markDone is not markdone.
  return (operation) => messagesByOperation.get(operation.name);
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

const sendOutput = async (
  message: Message,
  messaging: Messaging,
  call: Call<unknown, JsonObject>,
): Promise<void> => {
  // The use cases answer every operation that sends with its item, as Java's do; without one, Java fails too.
  if (call.output === undefined) {
    throw new Error(`${message.address}: the operation answered no item to send`);
  }
  const payload = message.payloadOf(call.output);
  // Checked before the write too; this check sees what the store has set itself.
  message.check(payload);
  await messaging.broker.publish(message.address, payload);
};

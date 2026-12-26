import type { JsonObject, Operation, Resource } from "@de-braighter/hexagon-core";
import {
  addCheckBeforeWrite,
  type Call,
  type IdCall,
  type ItemCall,
  type ListCall,
  type Part,
} from "@de-braighter/hexagon-flow";
import type { Message, Messaging } from "./broker.ts";
import { copyOf, namedPropertiesOf, onlyMembersOf, payloadCheckOf } from "./payload.ts";
import { channelAt } from "./receive.ts";

/**
 * The driven adapter of messages, as a step around the use cases: an operation that the resource sends on checks
 * its message before the store writes, from the item it is about to write, and sends it once the change is stored.
 * Where the items outlive the process, the message is stored with the change and goes out from there.
 * The message carries what its schema names, which may be less than the item, and must keep to that schema; a
 * message that breaks it ends the call with a problem, and nothing is stored (#105).
 */
export const sendingOf = (resource: Resource, useCases: Part, messaging: Messaging): Part => {
  const messageAt = messageByOperationOf(resource, messaging);
  const withMessage =
    <Input>(handle: (call: Call<Input, JsonObject>) => Promise<void>) =>
    async (call: Call<Input, JsonObject>): Promise<void> => {
      const form = messageAt(call.operation);
      if (form === undefined) {
        return handle(call);
      }
      addCheckBeforeWrite(call, (item) => form.check(form.payloadOf(item)));
      await sendAfter(
        () => handle(call),
        () => messageOf(form, call),
        messaging,
      );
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

/** The messages of one channel: the payload of an item, and the check that refuses a payload that breaks it. */
interface MessageForm {
  readonly address: string;
  payloadOf(item: JsonObject): JsonObject;
  check(payload: JsonObject): void;
}

/** The message that an operation sends, if it sends one, by the operation. */
const messageByOperationOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => MessageForm | undefined) => {
  const formsByOperation = new Map<string, MessageForm>();
  for (const [operation, address] of resource.send) {
    messaging.broker.sendsOn?.(address);
    formsByOperation.set(operation, formOf(address, messaging));
  }
  // The declarations key each channel by the operation's name, as Java keys it by the operation: markDone is not markdone.
  return (operation) => formsByOperation.get(operation.name);
};

const formOf = (address: string, messaging: Messaging): MessageForm => {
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

/** The message of what an operation has answered. */
const messageOf = (form: MessageForm, call: Call<unknown, JsonObject>): Message => {
  // The use cases answer every operation that sends with its item, as Java's do; without one, Java fails too.
  if (call.output === undefined) {
    throw new Error(`${form.address}: the operation answered no item to send`);
  }
  const payload = form.payloadOf(call.output);
  // Checked before the write too; this check sees what the store has set itself.
  form.check(payload);
  return { id: crypto.randomUUID(), channel: form.address, payload };
};

const FIRST_ATTEMPT = 1;

/** Sends the message of a change, kept with the change where there is a post. */
const sendAfter = async (
  change: () => Promise<void>,
  messageOfChange: () => Message,
  { broker, post }: Messaging,
): Promise<void> => {
  if (post === undefined) {
    await change();
    await broker.publish({ ...messageOfChange(), attempt: FIRST_ATTEMPT });
    return;
  }
  const { postbox } = post;
  const message = await postbox.transact(async () => {
    await change();
    const kept = messageOfChange();
    await postbox.keep(kept);
    return kept;
  });
  // A change inside another one waits for nothing: its message goes out once the outermost change is stored.
  if (postbox.isInTransaction()) {
    postbox.afterCommit(() => void post.send(message));
    return;
  }
  const tried = post.send(message);
  if (broker.isInProcess(message.channel)) {
    await tried;
  }
};

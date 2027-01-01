import { AsyncLocalStorage } from "node:async_hooks";
import type { JsonObject, Operation, Resource } from "@de-braighter/hexagon-core";
import type { OutEvents } from "@de-braighter/hexagon-flow";
import type { Message, Messaging } from "./broker.ts";
import { copyOf, namedPropertiesOf, onlyMembersOf, payloadCheckOf } from "./payload.ts";
import { channelAt } from "./receive.ts";

/**
 * The driven adapter that announces the changes of a resource as messages. An operation that the resource sends on
 * has its message checked from the item it is about to write, and sent once the change is stored. Where the items
 * outlive the process, the message is stored with the change and goes out from there.
 * The message carries what its schema names, which may be less than the item, and must keep to that schema; a
 * message that breaks it ends the call with a problem, and nothing is stored (#105).
 */
export const outEventsOf = (resource: Resource, messaging: Messaging): OutEvents => {
  const formOf = formByOperationOf(resource, messaging);
  const waiting = new AsyncLocalStorage<Send[]>();
  return {
    check: (operation, item) => {
      const form = formOf(operation);
      form?.check(form.payloadOf(item));
    },
    announce: (operation, change) => {
      const form = formOf(operation);
      return form === undefined ? change() : sendAfter(change, form, messaging, waiting.getStore());
    },
    together: async (work) => {
      const sends: Send[] = [];
      const answer = await waiting.run(sends, work);
      for (const send of sends) {
        await send();
      }
      return answer;
    },
  };
};

/** The messages of one channel: the payload of an item, and the check that refuses a payload that breaks it. */
interface MessageForm {
  readonly address: string;
  payloadOf(item: JsonObject): JsonObject;
  check(payload: JsonObject): void;
}

/** The form of the message that an operation sends, if it sends one, by the operation. */
const formByOperationOf = (
  resource: Resource,
  messaging: Messaging,
): ((operation: Operation) => MessageForm | undefined) => {
  const formsByOperation = new Map<string, MessageForm>();
  for (const [operation, address] of resource.send) {
    messaging.broker.sendsOn?.(address);
    formsByOperation.set(operation, messageFormOf(address, messaging));
  }
  // The declarations key each channel by the operation's name, as Java keys it by the operation: markDone is not markdone.
  return (operation) => formsByOperation.get(operation.name);
};

const messageFormOf = (address: string, messaging: Messaging): MessageForm => {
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

/** The message of the item that a change has answered. */
const messageOf = (form: MessageForm, item: JsonObject): Message => {
  const payload = form.payloadOf(item);
  // Checked before the write too; this check sees what the store has set itself.
  form.check(payload);
  return { id: crypto.randomUUID(), channel: form.address, payload };
};

const FIRST_ATTEMPT = 1;

/** Hands a message to the broker. */
type Send = () => Promise<void>;

/**
 * Sends the message of a change, kept with the change where there is a post, and answers the changed item.
 * @param waiting where the message waits for the other changes that are stored with this one, if there are any
 */
const sendAfter = async (
  change: () => Promise<JsonObject>,
  form: MessageForm,
  { broker, post, witness }: Messaging,
  waiting: Send[] | undefined,
): Promise<JsonObject> => {
  if (post === undefined) {
    const item = await change();
    const sent = messageOf(form, item);
    const send: Send = async () => {
      witness?.sent(sent);
      await broker.publish({ ...sent, attempt: FIRST_ATTEMPT });
    };
    // Of several changes that are stored together none is told before the last one is there.
    await (waiting === undefined ? send() : waiting.push(send));
    return item;
  }
  const { postbox } = post;
  const { item, message } = await postbox.transact(async () => {
    const changed = await change();
    const kept = messageOf(form, changed);
    await postbox.keep(kept);
    return { item: changed, message: kept };
  });
  // A change inside another one waits for nothing: its message goes out once the outermost change is stored.
  if (postbox.isInTransaction()) {
    postbox.afterCommit(() => {
      witness?.sent(message);
      void post.send(message);
    });
    return item;
  }
  witness?.sent(message);
  const tried = post.send(message);
  if (broker.isInProcess(message.channel)) {
    await tried;
  }
  return item;
};

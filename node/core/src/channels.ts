import { dirname, resolve as resolvePath } from "node:path";
import { isList, isObject, type Json, memberOf, membersOf, textOf, valueAt } from "./json.ts";
import { selfContainedOf } from "./references.ts";
import { MESSAGES, yamlOf } from "./yaml-file.ts";

const messagesOf = (file: string): Json => yamlOf(file, MESSAGES);

/** A channel of the AsyncAPI contract. */
export interface Channel {
  /** Whether the application receives messages on it. */
  readonly receive: boolean;
  /** Whether the application sends messages on it. */
  readonly send: boolean;
  /** The schema of the message, with everything it refers to in its place. */
  readonly payload: Json;
}

/** The two actions that an operation of AsyncAPI may have. */
export const ChannelAction = { send: "send", receive: "receive" } as const;
export type ChannelAction = (typeof ChannelAction)[keyof typeof ChannelAction];

const ACTIONS: readonly string[] = Object.values(ChannelAction);

/** A place in a file, so that a reference found there can be followed. */
interface Place {
  readonly file: string;
  readonly node: Json | undefined;
}

/** Follows references, also into other files: a channel or an item is described only once. */
const resolvedPlace = (start: Place): Place => {
  let place = start;
  while (memberOf(place.node, "$ref") !== undefined) {
    const reference = textOf(memberOf(place.node, "$ref"));
    const hash = reference.indexOf("#");
    const target =
      hash === 0
        ? place.file
        : resolvePath(dirname(place.file), hash < 0 ? reference : reference.slice(0, hash));
    place = { file: target, node: valueAt(messagesOf(target), hash < 0 ? "" : reference.slice(hash + 1)) };
  }
  return place;
};

/** The channels of a plain AsyncAPI 3 document by address. No extensions are needed or used. */
export const channelsOf = (file: string, problems: string[]): ReadonlyMap<string, Channel> => {
  const channels = new Map<string, Channel>();
  for (const [name, operation] of membersOf(memberOf(messagesOf(file), "operations"))) {
    readOperation(file, name, operation, channels, problems);
  }
  return new Map([...channels.entries()].sort(([first], [second]) => (first < second ? -1 : 1)));
};

const readOperation = (
  file: string,
  name: string,
  operation: Json,
  channels: Map<string, Channel>,
  problems: string[],
): void => {
  const channel = resolvedPlace({ file, node: memberOf(operation, "channel") });
  const address = textOf(memberOf(channel.node, "address"));
  const action = textOf(memberOf(operation, "action"));
  if (address === "" || !ACTIONS.includes(action)) {
    problems.push(`asyncapi operation ${name}: needs action send or receive and a channel with an address`);
    return;
  }
  const messages = memberOf(channel.node, "messages");
  const first = isObject(messages) || isList(messages) ? Object.values(messages)[0] : undefined;
  const message = first ?? messages;
  // The payload is checked on its own, so everything it refers to is put in its place.
  const payload = selfContainedOf(
    channel.file,
    memberOf(message, "payload") ?? null,
    false,
    messagesOf,
    problems,
  );
  const known = channels.get(address);
  channels.set(address, {
    receive: (known?.receive ?? false) || action === ChannelAction.receive,
    send: (known?.send ?? false) || action === ChannelAction.send,
    payload,
  });
};

import type { Channel, JsonObject } from "@de-braighter/hexagon-core";
import type { SchemaCheckOf } from "./payload.ts";
import type { Post } from "./post.ts";

/** One message on its way. Its id stays the same however often it is delivered. */
export interface Message {
  readonly id: string;
  readonly channel: string;
  readonly payload: JsonObject;
}

/** A message that is handed over, and how many times that has been tried by now, this time included. */
export interface Delivery extends Message {
  readonly attempt: number;
}

/** What came of a delivery: nothing where it is done, or the pause after which it has to come again. */
export interface Outcome {
  readonly againAfterMilliseconds?: number;
  /** Whether the receiver has given up and set the message aside. A broker treats it as done. */
  readonly isSetAside?: boolean;
}

export const DONE: Outcome = {};

/** What a receiver does with one message. It throws what it cannot handle where nobody keeps the message for it. */
export type Receiver = (delivery: Delivery) => Promise<Outcome>;

/** A receiver of one channel, by a name that is its own in the whole application and the same after every start. */
export interface Subscription {
  readonly name: string;
  readonly channel: string;
  readonly receive: Receiver;
}

/** What the message adapters need from a message broker, whatever the product, as the Java build's `Broker` names it. */
export interface Broker {
  /**
   * Whether a publish on the channel ends only once every receiver has had the message, as in a broker inside the
   * process. Then a sender may wait for it, so that its caller sees what the message has done.
   */
  isInProcess(channel: string): boolean;
  /** Ends once the broker keeps the message, or once every receiver has had it. */
  publish(delivery: Delivery): Promise<Outcome>;
  subscribe(subscription: Subscription): void;
  /** Hears of a channel that the application sends on, so that a broker outside can miss it at the start. */
  sendsOn?(channel: string): void;
  /** Begins to deliver, once every receiver has subscribed and its data is ready. */
  start?(): Promise<void>;
  /** Delivers no other message and ends once those under way are handled. A publish still works afterwards. */
  stop?(): Promise<void>;
}

/** Hears of the messages of one part, for whoever runs the application. */
export interface MessageWitness {
  /** A message that its change has sent, once that change is stored. */
  sent(message: Message): void;
  /** The receiver, such as `/loans create`, which tells what it does. */
  receiverOf(receiver: string, receive: Receiver): Receiver;
}

/** What the adapters of messages of one part of an application share. */
export interface Messaging {
  /** The name of the part, "" for the application itself. */
  readonly part: string;
  readonly channels: ReadonlyMap<string, Channel>;
  readonly broker: Broker;
  readonly schemaCheckOf: SchemaCheckOf;
  /** Keeps the messages beside the items, where the items outlive the process. */
  readonly post?: Post;
  readonly witness?: MessageWitness;
}

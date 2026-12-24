import type { Channel, JsonObject } from "@de-braighter/hexagon-core";
import type { SchemaCheckOf } from "./payload.ts";

/** What a receiver does with one message. It throws a problem if it cannot handle it. */
export type Receiver = (payload: JsonObject) => Promise<void>;

/**
 * What the message adapters need from a message broker, whatever the product, as the Java build's `Broker` names
 * it. A publish ends once every receiver has had the message, so a sender may rely on its delivery.
 */
export interface Broker {
  publish(channel: string, payload: JsonObject): Promise<void>;
  subscribe(channel: string, receiver: Receiver): void;
}

/** What the adapters of messages of one application share: its channels, its broker and its check of a payload. */
export interface Messaging {
  readonly channels: ReadonlyMap<string, Channel>;
  readonly broker: Broker;
  readonly schemaCheckOf: SchemaCheckOf;
}

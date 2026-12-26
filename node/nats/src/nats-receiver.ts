import { setTimeout as pause } from "node:timers/promises";
import type { JsonObject } from "@de-braighter/hexagon-core";
import type { Subscription } from "@de-braighter/hexagon-messages";
import {
  AckPolicy,
  type Consumer,
  DeliverPolicy,
  type JetStreamClient,
  type JetStreamManager,
  type JsMsg,
} from "@nats-io/jetstream";
import { consumerNameOf } from "./names.ts";

/** What a receiver needs of the broker it belongs to. */
export interface Desk {
  readonly manager: JetStreamManager;
  readonly client: JetStreamClient;
  readonly says: (line: string) => void;
}

const NANOSECONDS_PER_MILLISECOND = 1_000_000;

/** After how long without a sign of life NATS gives a message to another instance, in milliseconds. */
const SILENCE_MILLISECONDS = 30_000;
const SIGN_OF_LIFE_MILLISECONDS = 10_000;

/** How long one question for the next message stays open, which is also how long a stop may wait for it. */
const QUESTION_MILLISECONDS = 2_000;

/** The pause before the broker is asked again after it failed, in milliseconds. */
const FAILURE_MILLISECONDS = 5_000;

/** The header with the id of a message. NATS names it, and knows a message that comes twice by it. */
const ID_HEADER = "Nats-Msg-Id";

/**
 * Gives a subscription its messages, one after another in the order of the stream. NATS hands out no other one until
 * this one is done, to no instance of the application, so that the order holds for all of them together.
 */
export class NatsReceiver {
  readonly #desk: Desk;
  readonly #subscription: Subscription;
  readonly #stream: string;
  readonly #name: string;
  readonly #stopping = new AbortController();
  #underWay: Promise<void> = Promise.resolve();
  #lastFailure: string | undefined;

  constructor(desk: Desk, application: string, subscription: Subscription, stream: string) {
    this.#desk = desk;
    this.#subscription = subscription;
    this.#stream = stream;
    this.#name = consumerNameOf(application, subscription.name);
  }

  async start(): Promise<void> {
    const consumer = await this.#consumer();
    this.#underWay = this.#receiveAll(consumer);
  }

  /** Takes no other message and ends once the one under way is handled. */
  async stop(): Promise<void> {
    this.#stopping.abort();
    await this.#underWay;
  }

  /** Makes what remembers how far this receiver is, or finds the one that an earlier start has made. */
  async #consumer(): Promise<Consumer> {
    await this.#desk.manager.consumers.add(this.#stream, {
      durable_name: this.#name,
      filter_subject: this.#subscription.channel,
      ack_policy: AckPolicy.Explicit,
      ack_wait: SILENCE_MILLISECONDS * NANOSECONDS_PER_MILLISECOND,
      max_ack_pending: 1,
      // Whoever receives for the first time gets what is sent from now on, not the past of the stream.
      deliver_policy: DeliverPolicy.New,
    });
    return this.#desk.client.consumers.get(this.#stream, this.#name);
  }

  async #receiveAll(first: Consumer): Promise<void> {
    let consumer: Consumer | undefined = first;
    while (!this.#stopping.signal.aborted) {
      try {
        consumer ??= await this.#consumer();
        const message = await consumer.next({ expires: QUESTION_MILLISECONDS });
        this.#lastFailure = undefined;
        if (message !== null) {
          await this.#receive(message);
        }
      } catch (error) {
        // Somebody may have removed what remembers the place in the stream, so the next try makes it again.
        consumer = undefined;
        this.#tellOnce(error);
        await pause(FAILURE_MILLISECONDS, undefined, { signal: this.#stopping.signal }).catch(
          () => undefined,
        );
      }
    }
  }

  async #receive(message: JsMsg): Promise<void> {
    if (this.#stopping.signal.aborted) {
      message.nak();
      return;
    }
    const id = message.headers?.get(ID_HEADER) || `${message.info.stream}:${message.info.streamSequence}`;
    const payload = objectOf(message);
    if (payload === undefined) {
      message.term("no object of JSON");
      this.#desk.says(
        `Message ${id} on ${this.#subscription.channel} is no object of JSON, so nobody can read it`,
      );
      return;
    }
    const alive = setInterval(() => message.working(), SIGN_OF_LIFE_MILLISECONDS);
    try {
      const { againAfterMilliseconds } = await this.#subscription.receive({
        id,
        channel: this.#subscription.channel,
        payload,
        attempt: message.info.deliveryCount,
      });
      if (againAfterMilliseconds === undefined) {
        // Without the answer of the broker the message might come again. The receiver would know it, but not in vain.
        await message.ackAck();
      } else {
        message.nak(againAfterMilliseconds);
      }
    } finally {
      clearInterval(alive);
    }
  }

  /** The broker may be away for a while. The log hears of it once. */
  #tellOnce(error: unknown): void {
    const failure = error instanceof Error ? error.message : String(error);
    if (failure !== this.#lastFailure) {
      this.#desk.says(`${this.#subscription.name}: the broker gives no messages now: ${failure}`);
    }
    this.#lastFailure = failure;
  }
}

const objectOf = (message: JsMsg): JsonObject | undefined => {
  try {
    const value: unknown = JSON.parse(message.string());
    return typeof value === "object" && value !== null && !Array.isArray(value)
      ? (value as JsonObject)
      : undefined;
  } catch {
    return undefined;
  }
};

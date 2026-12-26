import type { Broker, Delivery, Subscription } from "@de-braighter/hexagon-messages";
import { DONE } from "@de-braighter/hexagon-messages";
import { type JetStreamClient, type JetStreamManager, jetstream, jetstreamManager } from "@nats-io/jetstream";
import { connect, type NatsConnection } from "@nats-io/transport-node";
import type { NatsAddress } from "./address.ts";
import { addressProblemOf } from "./names.ts";
import { NatsReceiver } from "./nats-receiver.ts";

/** A broker outside the process, with a connection that whoever opened it closes. */
export interface NatsBroker extends Broker {
  start(): Promise<void>;
  stop(): Promise<void>;
  close(): Promise<void>;
}

/** How long the broker may take to say that it keeps a message, in milliseconds. */
const PUBLISH_MILLISECONDS = 5_000;
const FOREVER = -1;

type Says = (line: string) => void;

/**
 * Connects to NATS, whose streams keep the messages. The environment makes the streams, since it decides how long
 * and how often a message is kept. The application makes what remembers how far each of its receivers is.
 *
 * @param application its name, which no other application at the broker may have
 */
export const natsBrokerOf = async (
  address: NatsAddress,
  application: string,
  says: Says,
): Promise<NatsBroker> => {
  const connection = await connect({
    servers: [...address.servers],
    name: application,
    // A broker that is away for a while must not end the application, whose messages wait beside its items.
    maxReconnectAttempts: FOREVER,
    ...(address.isEncrypted ? { tls: {} } : {}),
    ...(address.user === undefined ? {} : { user: address.user, pass: address.password }),
  });
  void tellOfConnection(connection, says);
  try {
    return new JetStreamBroker(connection, await jetstreamManager(connection), application, says);
  } catch (error) {
    await connection.close();
    throw new Error("The broker offers no JetStream, which keeps the messages", { cause: error });
  }
};

const tellOfConnection = async (connection: NatsConnection, says: Says): Promise<void> => {
  for await (const { type } of connection.status()) {
    if (type === "disconnect") {
      says("The broker is away. Messages wait until it is back");
    }
    if (type === "reconnect") {
      says("The broker is back");
    }
  }
};

class JetStreamBroker implements NatsBroker {
  readonly #connection: NatsConnection;
  readonly #client: JetStreamClient;
  readonly #manager: JetStreamManager;
  readonly #application: string;
  readonly #says: Says;
  readonly #sent = new Set<string>();
  readonly #subscriptions: Subscription[] = [];
  #receivers: readonly NatsReceiver[] = [];

  constructor(connection: NatsConnection, manager: JetStreamManager, application: string, says: Says) {
    this.#connection = connection;
    this.#client = jetstream(connection);
    this.#manager = manager;
    this.#application = application;
    this.#says = says;
  }

  isInProcess(): boolean {
    return false;
  }

  sendsOn(channel: string): void {
    this.#sent.add(channel);
  }

  subscribe(subscription: Subscription): void {
    this.#subscriptions.push(subscription);
  }

  /** Ends once a stream keeps the message. The id lets NATS drop one that it has kept a moment ago. */
  async publish({ id, channel, payload }: Delivery): Promise<typeof DONE> {
    await this.#client.publish(channel, JSON.stringify(payload), {
      msgID: id,
      timeout: PUBLISH_MILLISECONDS,
    });
    return DONE;
  }

  /** Finds the stream of every channel, or names all channels without one, and begins to receive. */
  async start(): Promise<void> {
    const channels = [
      ...new Set([...this.#sent, ...this.#subscriptions.map(({ channel }) => channel)]),
    ].sort();
    const streamsByChannel = new Map<string, string>();
    const problems: string[] = [];
    for (const channel of channels) {
      const problem = addressProblemOf(channel);
      const stream = problem === undefined ? await this.#streamOf(channel) : undefined;
      if (stream === undefined) {
        problems.push(problem ?? `the broker has no stream for the channel ${channel}`);
      } else {
        streamsByChannel.set(channel, stream);
      }
    }
    if (problems.length > 0) {
      throw new Error(
        ["The broker does not fit the application:", ...problems.map((one) => `- ${one}`)].join("\n"),
      );
    }
    this.#receivers = this.#subscriptions.map(
      (subscription) =>
        new NatsReceiver(
          { manager: this.#manager, client: this.#client, says: this.#says },
          this.#application,
          subscription,
          streamsByChannel.get(subscription.channel) ?? "",
        ),
    );
    await Promise.all(this.#receivers.map((receiver) => receiver.start()));
  }

  async stop(): Promise<void> {
    await Promise.all(this.#receivers.map((receiver) => receiver.stop()));
  }

  async close(): Promise<void> {
    await this.stop();
    await this.#connection.close();
  }

  async #streamOf(channel: string): Promise<string | undefined> {
    const names = await this.#manager.streams.names(channel).next();
    return names[0];
  }
}

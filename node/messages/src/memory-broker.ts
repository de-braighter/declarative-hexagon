import type { JsonObject } from "@de-braighter/hexagon-core";
import type { Broker, Receiver } from "./broker.ts";
import { copyOf } from "./payload.ts";

/** A broker inside the process that remembers what it delivered and what its receivers could not handle. */
export interface MemoryBroker extends Broker {
  /** Everything that was published on a channel, oldest first. */
  published(channel: string): readonly JsonObject[];
  /** What receivers could not handle, oldest first, each as the channel and the words of the problem. */
  failures(): readonly string[];
}

/**
 * A broker inside the process, for examples and tests, as the Java build's `InMemoryBroker`: it delivers at once,
 * to receivers in the same process only, one after another in the order they subscribed.
 */
export const memoryBrokerOf = (): MemoryBroker => {
  const receiversByChannel = new Map<string, Receiver[]>();
  const publishedByChannel = new Map<string, JsonObject[]>();
  const failures: string[] = [];
  const deliver = async (channel: string, receiver: Receiver, payload: JsonObject): Promise<void> => {
    // A receiver that fails must not fail the sender, whose change is stored by now, nor the other receivers.
    try {
      await receiver(copyOf(payload));
    } catch (problem) {
      failures.push(`${channel}: ${problem instanceof Error ? problem.message : String(problem)}`);
    }
  };
  return {
    publish: async (channel, payload) => {
      listOf(publishedByChannel, channel).push(copyOf(payload));
      for (const receiver of [...listOf(receiversByChannel, channel)]) {
        await deliver(channel, receiver, payload);
      }
    },
    subscribe: (channel, receiver) => {
      listOf(receiversByChannel, channel).push(receiver);
    },
    published: (channel) => [...(publishedByChannel.get(channel) ?? [])],
    failures: () => [...failures],
  };
};

const listOf = <Value>(valuesByChannel: Map<string, Value[]>, channel: string): Value[] => {
  const known = valuesByChannel.get(channel);
  if (known !== undefined) {
    return known;
  }
  const created: Value[] = [];
  valuesByChannel.set(channel, created);
  return created;
};

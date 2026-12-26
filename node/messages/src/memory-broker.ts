import type { JsonObject } from "@de-braighter/hexagon-core";
import type { Broker } from "./broker.ts";
import { copyOf } from "./payload.ts";
import { processBrokerOf } from "./process-broker.ts";

/** A broker inside the process that remembers what it delivered and what its receivers could not handle. */
export interface MemoryBroker extends Broker {
  /** Everything that was published on a channel, oldest first. */
  published(channel: string): readonly JsonObject[];
  /** What receivers could not handle, oldest first, each as the channel and the words of the problem. */
  failures(): readonly string[];
}

/** A broker inside the process, for examples and tests, as the Java build's `InMemoryBroker`: it remembers everything. */
export const memoryBrokerOf = (): MemoryBroker => {
  const publishedByChannel = new Map<string, JsonObject[]>();
  const failures: string[] = [];
  const broker = processBrokerOf(({ channel }, problem) => {
    failures.push(`${channel}: ${problem instanceof Error ? problem.message : String(problem)}`);
  });
  return {
    ...broker,
    publish: (delivery) => {
      const { channel, payload } = delivery;
      publishedByChannel.set(channel, [...(publishedByChannel.get(channel) ?? []), copyOf(payload)]);
      return broker.publish(delivery);
    },
    published: (channel) => [...(publishedByChannel.get(channel) ?? [])],
    failures: () => [...failures],
  };
};

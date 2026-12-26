import type { Broker } from "./broker.ts";

/**
 * One broker made of two: the messages that an application hides go through the one inside the process, since nobody
 * outside may see them, and all others through the one outside. Where that one is in the process too, it carries all.
 */
export const routedBrokerOf = (inside: Broker, outside: Broker, hidden: ReadonlySet<string>): Broker => {
  const brokerOf = (channel: string): Broker =>
    hidden.has(channel) && !outside.isInProcess(channel) ? inside : outside;
  return {
    isInProcess: (channel) => brokerOf(channel).isInProcess(channel),
    publish: (delivery) => brokerOf(delivery.channel).publish(delivery),
    subscribe: (subscription) => brokerOf(subscription.channel).subscribe(subscription),
    sendsOn: (channel) => brokerOf(channel).sendsOn?.(channel),
  };
};

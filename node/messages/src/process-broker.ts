import { type Broker, type Delivery, DONE, type Outcome, type Subscription } from "./broker.ts";
import { copyOf } from "./payload.ts";

/** Hears of a message that a receiver could not handle and that nobody keeps for it. */
export type Lost = (delivery: Delivery, problem: unknown) => void;

/** Tells of a lost message without its content, which may be personal. */
export const lostTo =
  (says: (line: string) => void): Lost =>
  ({ id, channel }) =>
    says(`Message ${id} on ${channel} is lost, since a receiver could not handle it`);

/**
 * A broker inside the process: it delivers at once, to receivers in the same process only, one after another in the
 * order they subscribed. It keeps nothing. Whether a message comes again is up to the sender, who asks the receivers
 * that had it once more, too.
 */
export const processBrokerOf = (lost: Lost): Broker => {
  const subscriptionsByChannel = new Map<string, Subscription[]>();
  const deliver = async (subscription: Subscription, delivery: Delivery): Promise<Outcome> => {
    // A receiver that fails must not fail the sender, whose change is stored by now, nor the other receivers.
    try {
      return await subscription.receive({ ...delivery, payload: copyOf(delivery.payload) });
    } catch (problem) {
      lost(delivery, problem);
      return DONE;
    }
  };
  return {
    isInProcess: () => true,
    publish: async (delivery) => {
      const outcomes: Outcome[] = [];
      for (const subscription of [...(subscriptionsByChannel.get(delivery.channel) ?? [])]) {
        outcomes.push(await deliver(subscription, delivery));
      }
      return latestOf(outcomes);
    },
    subscribe: (subscription) => {
      const { channel } = subscription;
      subscriptionsByChannel.set(channel, [...(subscriptionsByChannel.get(channel) ?? []), subscription]);
    },
  };
};

/** Done once every receiver is, and otherwise after the longest pause that one of them asks for. */
const latestOf = (outcomes: readonly Outcome[]): Outcome => {
  const pauses = outcomes.flatMap(({ againAfterMilliseconds }) => againAfterMilliseconds ?? []);
  return pauses.length === 0 ? DONE : { againAfterMilliseconds: Math.max(...pauses) };
};

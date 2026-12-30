import type { JsonObject } from "@de-braighter/hexagon-core";
import { type Delivery, DONE, type Outcome, type Receiver } from "./broker.ts";
import type { PayloadCheck } from "./payload.ts";
import type { Post } from "./post.ts";
import { MOST_ATTEMPTS, pauseAfter } from "./retries.ts";

const SET_ASIDE: Outcome = { ...DONE, isSetAside: true };

/** What a receiver does with the messages of a channel: the check of a payload, and the call that it stands for. */
export interface Handling {
  /** The receiver among those of its part, such as `/loans create`. */
  readonly receiver: string;
  readonly check: PayloadCheck;
  readonly call: (payload: JsonObject) => Promise<unknown>;
}

/**
 * A receiver that lets every message have its effect once: it notes the message in the transaction of its change. A
 * message that it cannot handle comes again after a growing pause, and is set aside after the last try. One that
 * breaks its channel is set aside at once, since it stays as it is.
 */
export const receiveOnceOf = ({ receiver, check, call }: Handling, post: Post): Receiver => {
  const { postbox, says } = post;
  const handle = (delivery: Delivery): Promise<void> =>
    postbox.transact(async () => {
      if (await postbox.note(receiver, delivery)) {
        await call(delivery.payload);
      }
    });
  const setAside = async (delivery: Delivery, problem: unknown): Promise<Outcome> => {
    await postbox.transact(async () => {
      if (await postbox.note(receiver, delivery)) {
        await postbox.setAside(receiver, delivery, wordsOf(problem));
      }
    });
    says(
      `${receiver}: message ${delivery.id} on ${delivery.channel} was set aside, since it cannot be handled`,
    );
    return SET_ASIDE;
  };
  const again = (delivery: Delivery): Outcome => {
    const againAfterMilliseconds = pauseAfter(delivery.attempt);
    says(`${receiver}: message ${delivery.id} on ${delivery.channel} cannot be handled yet and comes again`);
    return { againAfterMilliseconds };
  };
  return async (delivery) => {
    const broken = problemOf(() => check(delivery.payload));
    try {
      if (broken !== undefined) {
        return await setAside(delivery, broken);
      }
      await handle(delivery);
      return DONE;
    } catch (problem) {
      if (broken !== undefined || delivery.attempt < MOST_ATTEMPTS) {
        return again(delivery);
      }
      // Without its database it cannot set anything aside either, so the message has to come again.
      return setAside(delivery, problem).catch(() => again(delivery));
    }
  };
};

const problemOf = (work: () => void): unknown => {
  try {
    work();
    return undefined;
  } catch (problem) {
    return problem;
  }
};

const wordsOf = (problem: unknown): string => (problem instanceof Error ? problem.message : String(problem));

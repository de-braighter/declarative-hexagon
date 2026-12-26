import type { Broker, Delivery, Message, Outcome } from "./broker.ts";
import type { Postbox } from "./postbox.ts";
import { pauseAfter } from "./retries.ts";

/** What sends the kept messages of one part of an application. */
export interface Post {
  readonly postbox: Postbox;
  readonly says: (line: string) => void;
  /**
   * Sends what has been kept. Ends once the message has been tried, or cannot be tried now because others stand
   * before it.
   */
  send(message: Message): Promise<void>;
  /** Ends the message under way and sends no other. What is left goes out after the next start. */
  stop(): Promise<void>;
}

/** How often the post looks for messages that another instance has left, in milliseconds. */
const ROUND_MILLISECONDS = 5_000;

/** How often old notes are forgotten, in milliseconds. */
const FORGETTING_MILLISECONDS = 3_600_000;

/** The post of a part, which sends each kept message to the broker until that one has it. */
export const postOf = (postbox: Postbox, broker: Broker, says: (line: string) => void): Post => {
  const rounds = new Rounds(postbox, broker, says);
  const everyRound = setInterval(() => rounds.wake(), ROUND_MILLISECONDS).unref();
  const forgetting = setInterval(() => {
    postbox.forgetOldNotes().catch((error: unknown) => rounds.tellOnce(error));
  }, FORGETTING_MILLISECONDS).unref();
  return {
    postbox,
    says,
    send: (message) => rounds.waitFor(message),
    stop: async () => {
      clearInterval(everyRound);
      clearInterval(forgetting);
      await rounds.stop();
    },
  };
};

/** Sends the kept messages in rounds, one round at a time, each until no message is due. */
class Rounds {
  readonly #postbox: Postbox;
  readonly #broker: Broker;
  readonly #says: (line: string) => void;
  readonly #waitingById = new Map<string, () => void>();
  #underWay: Promise<void> | undefined;
  #isAskedAgain = false;
  #isStopped = false;
  #lastFailure: string | undefined;

  constructor(postbox: Postbox, broker: Broker, says: (line: string) => void) {
    this.#postbox = postbox;
    this.#broker = broker;
    this.#says = says;
  }

  /** Starts a round, or asks the one under way to look once more. */
  wake(): void {
    if (this.#underWay !== undefined) {
      this.#isAskedAgain = true;
      return;
    }
    this.#underWay = this.#sendAll()
      .catch((error: unknown) => this.tellOnce(error))
      .finally(() => {
        this.#underWay = undefined;
        for (const id of [...this.#waitingById.keys()]) {
          this.#endWait(id);
        }
      });
  }

  /** Ends once the message has been tried, or once a round could not get to it. */
  waitFor(message: Message): Promise<void> {
    return new Promise((resolve) => {
      this.#waitingById.set(message.id, resolve);
      this.wake();
    });
  }

  async stop(): Promise<void> {
    this.#isStopped = true;
    await this.#underWay;
  }

  /** The database may be away for a while. The next round tries again, and the log hears of it once. */
  tellOnce(error: unknown): void {
    const failure = wordsOf(error);
    if (failure !== this.#lastFailure) {
      this.#says(`The kept messages cannot be sent now: ${failure}`);
    }
    this.#lastFailure = failure;
  }

  async #sendAll(): Promise<void> {
    do {
      this.#isAskedAgain = false;
      await this.#sendDue();
    } while (this.#isAskedAgain && !this.#isStopped);
    this.#lastFailure = undefined;
  }

  async #sendDue(): Promise<void> {
    while (!this.#isStopped) {
      const sent = await this.#postbox.sendNext((delivery) => this.#publish(delivery));
      if (sent === undefined) {
        return;
      }
      this.#endWait(sent.id);
    }
  }

  async #publish(delivery: Delivery): Promise<Outcome> {
    const outcome = await this.#outcomeOf(delivery);
    const pause = outcome.againAfterMilliseconds;
    if (pause !== undefined && pause < ROUND_MILLISECONDS) {
      setTimeout(() => this.wake(), pause).unref();
    }
    return outcome;
  }

  /** What came of a publish. A broker that is away gets the message later, however long that takes. */
  async #outcomeOf(delivery: Delivery): Promise<Outcome> {
    try {
      return await this.#broker.publish(delivery);
    } catch (error) {
      this.#says(`Message ${delivery.id} on ${delivery.channel} could not be sent yet: ${wordsOf(error)}`);
      return { againAfterMilliseconds: pauseAfter(delivery.attempt) };
    }
  }

  #endWait(id: string): void {
    this.#waitingById.get(id)?.();
    this.#waitingById.delete(id);
  }
}

const wordsOf = (error: unknown): string => (error instanceof Error ? error.message : String(error));

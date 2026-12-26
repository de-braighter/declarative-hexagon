import process from "node:process";
import { createInterface } from "node:readline";
import type { Readable, Writable } from "node:stream";
import { isObject, type Json, type JsonObject, memberOf } from "@de-braighter/hexagon-core";
import { jsonOfText } from "@de-braighter/hexagon-flow";
import { type Broker, DONE, type Outcome, type Subscription } from "./broker.ts";
import { lineOf, StdioWord } from "./stdio-lines.ts";

/** The broker of a test that runs this build as a process: it names what the process receives, before it listens. */
export interface StdioBroker extends Broker {
  /** Starts to read the lines of the test; every subscription must stand by then. */
  open(): void;
}

/** What waits for the test's answer to one publish. */
interface Waiting {
  readonly resolve: () => void;
  readonly reject: (problem: Error) => void;
}

type Write = (members: JsonObject) => void;

/**
 * A broker that lives in the test which started this process, reached over its standard input and output, one JSON
 * object per line. So the test's broker sees every message of this build as it sees those of the Java build in its
 * own process: a publish waits until the test's broker has delivered it, and a delivery waits until its receiver here
 * has handled it. Only a launcher of tests asks for it; the application itself never reads its input otherwise.
 */
export const stdioBrokerOf = (input: Readable, output: Writable): StdioBroker => {
  const write: Write = (members) => {
    output.write(`${lineOf(members)}\n`);
  };
  const subscriptions: Subscription[] = [];
  const publishing = publishingOf(write);
  const read = (line: string): void => {
    const message = messageOf(line);
    const answered = memberOf(message, StdioWord.published);
    if (typeof answered === "number") {
      publishing.answer(answered);
    } else if (memberOf(message, StdioWord.deliver) !== undefined) {
      void deliver(message, subscriptions, write);
    } else {
      process.stderr.write(
        `The broker of the test wrote a line that is no answer and no delivery: ${line}\n`,
      );
    }
  };
  return {
    isInProcess: () => true,
    publish: async ({ channel, payload }): Promise<Outcome> => {
      await publishing.publish(channel, payload);
      return DONE;
    },
    subscribe: (subscription) => {
      subscriptions.push(subscription);
      write({ [StdioWord.subscribe]: subscription.channel });
    },
    open: () => {
      createInterface({ input }).on("line", read).on("close", publishing.close);
    },
  };
};

/** The publishes that wait for the test's answer, each by its number. */
const publishingOf = (write: Write) => {
  const waitingByNumber = new Map<number, Waiting>();
  let publishCount = 0;
  return {
    publish: (channel: string, payload: JsonObject): Promise<void> => {
      publishCount += 1;
      const publishNumber = publishCount;
      const published = new Promise<void>((resolve, reject) =>
        waitingByNumber.set(publishNumber, { resolve, reject }),
      );
      write({
        [StdioWord.publish]: channel,
        [StdioWord.number]: publishNumber,
        [StdioWord.payload]: payload,
      });
      return published;
    },
    answer: (publishNumber: number): void => {
      waitingByNumber.get(publishNumber)?.resolve();
      waitingByNumber.delete(publishNumber);
    },
    // Without the test, no publish can end: each one that waits fails, so its call ends instead of hanging.
    close: (): void => {
      for (const waiting of waitingByNumber.values()) {
        waiting.reject(new Error("The broker of the test has gone"));
      }
      waitingByNumber.clear();
    },
  };
};

/** Hands a delivery to its receiver and answers it, with the problem the receiver met or with null. */
const deliver = async (
  message: Json,
  subscriptions: readonly Subscription[],
  write: Write,
): Promise<void> => {
  const number = memberOf(message, StdioWord.subscription);
  const payload = memberOf(message, StdioWord.payload);
  const subscription = typeof number === "number" ? subscriptions[number] : undefined;
  const failure =
    subscription === undefined
      ? `This process has no subscription ${String(number)}`
      : await failureOf(subscription, isObject(payload) ? payload : {});
  write({
    [StdioWord.delivered]: memberOf(message, StdioWord.deliver) ?? null,
    [StdioWord.failure]: failure,
  });
};

/** The members of a line, or none if it is no JSON, so that one broken line does not end the process. */
const messageOf = (line: string): Json => {
  try {
    return jsonOfText(line);
  } catch {
    return null;
  }
};

/** The words of the problem that the receiver met, or null if it handled the message. */
const failureOf = async ({ channel, receive }: Subscription, payload: JsonObject): Promise<string | null> => {
  try {
    await receive({ id: crypto.randomUUID(), channel, payload, attempt: 1 });
    return null;
  } catch (problem) {
    return problem instanceof Error ? problem.message : String(problem);
  }
};

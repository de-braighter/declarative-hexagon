import { createInterface } from "node:readline";
import type { Readable, Writable } from "node:stream";
import { isObject, type Json, type JsonObject, memberOf, textAt } from "@de-braighter/hexagon-core";
import { jsonOfText } from "@de-braighter/hexagon-flow";
import type { Broker, Receiver } from "./broker.ts";
import { lineOf, StdioWord } from "./stdio-lines.ts";

/** The broker of a test that runs this build as a process: it names what the process receives, before it listens. */
export interface StdioBroker extends Broker {
  /** Starts to read the lines of the test; every subscription must stand by then. */
  open(): void;
}

/**
 * A broker that lives in the test which started this process, reached over its standard input and output, one JSON
 * object per line. So the test's broker sees every message of this build as it sees those of the Java build in its
 * own process: a publish waits until the test's broker has delivered it, and a delivery waits until its receiver here
 * has handled it. Only a launcher of tests asks for it; the application itself never reads its input otherwise.
 */
export const stdioBrokerOf = (input: Readable, output: Writable): StdioBroker => {
  const receivers: Receiver[] = [];
  const waitingByNumber = new Map<number, () => void>();
  let published = 0;
  const write = (members: JsonObject): void => {
    output.write(`${lineOf(members)}\n`);
  };
  const deliver = async (number: number, subscription: number, payload: JsonObject): Promise<void> => {
    const failure = await failureOf(receivers[subscription], payload);
    write({ [StdioWord.delivered]: number, [StdioWord.failure]: failure });
  };
  const read = (line: string): void => {
    const message: Json = jsonOfText(line);
    const answered = memberOf(message, StdioWord.published);
    if (typeof answered === "number") {
      waitingByNumber.get(answered)?.();
      waitingByNumber.delete(answered);
      return;
    }
    const payload = memberOf(message, StdioWord.payload);
    void deliver(
      Number(textAt(message, StdioWord.deliver)),
      Number(textAt(message, StdioWord.subscription)),
      isObject(payload) ? payload : {},
    );
  };
  return {
    publish: (channel, payload) => {
      published += 1;
      const number = published;
      const answer = new Promise<void>((resolve) => waitingByNumber.set(number, resolve));
      write({ [StdioWord.publish]: channel, [StdioWord.number]: number, [StdioWord.payload]: payload });
      return answer;
    },
    subscribe: (channel, receiver) => {
      receivers.push(receiver);
      write({ [StdioWord.subscribe]: channel });
    },
    open: () => {
      createInterface({ input }).on("line", read);
    },
  };
};

/** The words of the problem that the receiver met, or null if it handled the message. */
const failureOf = async (receiver: Receiver | undefined, payload: JsonObject): Promise<string | null> => {
  try {
    await receiver?.(payload);
    return null;
  } catch (problem) {
    return problem instanceof Error ? problem.message : String(problem);
  }
};

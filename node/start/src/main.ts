#!/usr/bin/env node
import process from "node:process";
import { memoryBrokerOf, stdioBrokerOf } from "@de-braighter/hexagon-messages";
import { addressOf, endpointOf, startHttpServer } from "@de-braighter/hexagon-rest";
import { BrokerChoice, startArgumentsOf } from "./arguments.ts";
import { servedApplicationOf } from "./weave.ts";

/** The line a launcher waits for: it reads the address after the word. */
const LISTENING = "listening";

const EXIT_ON_WRONG_ARGUMENTS = 2;
const EXIT_ON_WRONG_FILES = 1;

const argumentsOrProblem = startArgumentsOf(process.argv.slice(2));
if (typeof argumentsOrProblem === "string") {
  process.stderr.write(`${argumentsOrProblem}\n`);
  process.exit(EXIT_ON_WRONG_ARGUMENTS);
}
const stdioBroker =
  argumentsOrProblem.broker === BrokerChoice.stdio ? stdioBrokerOf(process.stdin, process.stdout) : undefined;
const application = (() => {
  try {
    return servedApplicationOf(argumentsOrProblem.weave, stdioBroker ?? memoryBrokerOf());
  } catch (error) {
    process.stderr.write(`${error instanceof Error ? error.message : String(error)}\n`);
    return process.exit(EXIT_ON_WRONG_FILES);
  }
})();
const server = await startHttpServer(endpointOf(application.servedByPath), argumentsOrProblem.port);
process.stdout.write(`${LISTENING} ${addressOf(server)}\n`);
// The test hears every subscription before the address, so it may publish as soon as it knows where to call.
stdioBroker?.open();
process.once("SIGTERM", () => server.close());

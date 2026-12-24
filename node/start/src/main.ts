#!/usr/bin/env node
import process from "node:process";
import { addressOf, endpointOf, startHttpServer } from "@de-braighter/hexagon-rest";
import { startArgumentsOf } from "./arguments.ts";
import { wovenOf } from "./weave.ts";

/** The line a launcher waits for: it reads the address after the word. */
const LISTENING = "listening";

const EXIT_ON_WRONG_ARGUMENTS = 2;
const EXIT_ON_WRONG_FILES = 1;

const argumentsOrProblem = startArgumentsOf(process.argv.slice(2));
if (typeof argumentsOrProblem === "string") {
  process.stderr.write(`${argumentsOrProblem}\n`);
  process.exit(EXIT_ON_WRONG_ARGUMENTS);
}
const woven = (() => {
  try {
    return wovenOf(argumentsOrProblem.weave);
  } catch (error) {
    process.stderr.write(`${error instanceof Error ? error.message : String(error)}\n`);
    return process.exit(EXIT_ON_WRONG_FILES);
  }
})();
for (const omission of woven.omissions) {
  process.stderr.write(`${omission}\n`);
}
const server = await startHttpServer(endpointOf(woven.servedByPath), argumentsOrProblem.port);
process.stdout.write(`${LISTENING} ${addressOf(server)}\n`);
process.once("SIGTERM", () => server.close());

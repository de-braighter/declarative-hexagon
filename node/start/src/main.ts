#!/usr/bin/env node
import process from "node:process";
import { startArgumentsOf } from "./arguments.ts";
import { addressOf, startServer } from "./server.ts";

/** The line a launcher waits for: it reads the address after the word. */
const LISTENING = "listening";

const EXIT_ON_WRONG_ARGUMENTS = 2;

const argumentsOrProblem = startArgumentsOf(process.argv.slice(2));
if (typeof argumentsOrProblem === "string") {
  process.stderr.write(`${argumentsOrProblem}\n`);
  process.exit(EXIT_ON_WRONG_ARGUMENTS);
}
const server = await startServer(argumentsOrProblem.port);
process.stdout.write(`${LISTENING} ${addressOf(server)}\n`);
process.once("SIGTERM", () => server.close());

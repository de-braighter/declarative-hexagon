#!/usr/bin/env node
import process from "node:process";
import { stdioBrokerOf } from "@de-braighter/hexagon-messages";
import { addressOf } from "@de-braighter/hexagon-rest";
import { agentsLineOf } from "./agents-line.ts";
import { BrokerChoice, startArgumentsOf } from "./arguments.ts";
import { type Hexagon, hexagonOf } from "./hexagon.ts";
import { asksForTask, taskArgumentsOf } from "./task-arguments.ts";
import { taskReportOf } from "./tasks.ts";

/** The line a launcher waits for: it reads the address after the word, and where invented persons begin. */
const LISTENING = "listening";

const EXIT_ON_WRONG_ARGUMENTS = 2;
const EXIT_ON_WRONG_FILES = 1;

/** Exits once the text has left: a pipe takes a long one in pieces, and an exit in between would cut it off. */
const exitWith = (text: string, output: NodeJS.WriteStream, exitCode: number): Promise<never> =>
  new Promise(() => output.write(text, () => process.exit(exitCode)));

/** A task starts nothing: it says what it has found, and the exit tells whether everything is right. */
const doTask = async (commandLine: readonly string[]): Promise<never> => {
  const task = taskArgumentsOf(commandLine);
  if (typeof task === "string") {
    return exitWith(`${task}\n`, process.stderr, EXIT_ON_WRONG_ARGUMENTS);
  }
  try {
    const { isRight, lines } = await taskReportOf(task);
    const text = lines.map((line) => `${line}\n`).join("");
    return await exitWith(text, process.stdout, isRight ? 0 : EXIT_ON_WRONG_FILES);
  } catch (error) {
    return exitWith(`${messageOf(error)}\n`, process.stderr, EXIT_ON_WRONG_FILES);
  }
};

const messageOf = (error: unknown): string => (error instanceof Error ? error.message : String(error));

const commandLine = process.argv.slice(2);
if (asksForTask(commandLine)) {
  await doTask(commandLine);
}
const argumentsOrProblem = startArgumentsOf(commandLine);
if (typeof argumentsOrProblem === "string") {
  process.stderr.write(`${argumentsOrProblem}\n`);
  process.exit(EXIT_ON_WRONG_ARGUMENTS);
}
const stdioBroker =
  argumentsOrProblem.broker === BrokerChoice.stdio ? stdioBrokerOf(process.stdin, process.stdout) : undefined;
/** What is worth knowing about the data goes to the errors, since the output belongs to a launcher and a broker. */
const says = (line: string): void => {
  process.stderr.write(`${line}\n`);
};
/** What is wrong with the files or the environment ends the start, with the words of the problem. */
const exitOnWrongFiles = (error: unknown): never => {
  says(messageOf(error));
  return process.exit(EXIT_ON_WRONG_FILES);
};
const hexagon: Hexagon = await hexagonOf({
  weave: argumentsOrProblem.weave,
  ...(stdioBroker === undefined ? {} : { broker: stdioBroker }),
  environment: process.env,
  code: argumentsOrProblem.code,
  ...(argumentsOrProblem.persons === undefined ? {} : { persons: argumentsOrProblem.persons }),
  ...(argumentsOrProblem.page === undefined ? {} : { page: argumentsOrProblem.page }),
  mcp: argumentsOrProblem.mcp,
  says,
}).catch(exitOnWrongFiles);
const server = await hexagon.listen(argumentsOrProblem.port);
const persons = hexagon.persons;
// The address where invented persons begin follows the address, as in the Java build's line.
process.stdout.write(
  `${LISTENING} ${addressOf(server)}${persons === undefined ? "" : ` ${persons.start}`}\n`,
);
if (argumentsOrProblem.mcp) {
  says(agentsLineOf(addressOf(server), hexagon.signIn?.address, persons));
}
// The test hears every subscription before the address, so it may publish as soon as it knows where to call.
stdioBroker?.open();
process.once("SIGTERM", () => {
  // A call under way still needs the stores, so they close after the last answer.
  server.close(() => void hexagon.close());
});

#!/usr/bin/env node
import process from "node:process";
import { stdioBrokerOf } from "@de-braighter/hexagon-messages";
import { addressOf } from "@de-braighter/hexagon-rest";
import { agentsLineOf } from "./agents-line.ts";
import { BrokerChoice, startArgumentsOf } from "./arguments.ts";
import { type Hexagon, hexagonOf } from "./hexagon.ts";
import { checkReportOf, scenarioReportOf, type TaskReport } from "./tasks.ts";

/** The line a launcher waits for: it reads the address after the word, and where invented persons begin. */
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
/** What is worth knowing about the data goes to the errors, since the output belongs to a launcher and a broker. */
const says = (line: string): void => {
  process.stderr.write(`${line}\n`);
};
/** What is wrong with the files or the environment ends the start, with the words of the problem. */
const exitOnWrongFiles = (error: unknown): never => {
  says(error instanceof Error ? error.message : String(error));
  return process.exit(EXIT_ON_WRONG_FILES);
};
/** A task that starts nothing: it says what it has found, and the exit tells whether everything is right. */
const end = async (task: Promise<TaskReport>): Promise<never> => {
  const { isRight, lines } = await task.catch(exitOnWrongFiles);
  process.stdout.write(lines.map((line) => `${line}\n`).join(""));
  return process.exit(isRight ? 0 : EXIT_ON_WRONG_FILES);
};
if (argumentsOrProblem.isCheck === true) {
  await end(checkReportOf(argumentsOrProblem.weave, argumentsOrProblem.code));
}
if (argumentsOrProblem.scenarios !== undefined) {
  const { scenarios, weave, code } = argumentsOrProblem;
  await end(scenarioReportOf(scenarios, weave, code));
}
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
  server.close();
  void hexagon.close();
});

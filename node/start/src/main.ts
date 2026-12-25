#!/usr/bin/env node
import process from "node:process";
import { MCP_PATH, mcpDoorOf } from "@de-braighter/hexagon-mcp";
import { memoryBrokerOf, stdioBrokerOf } from "@de-braighter/hexagon-messages";
import { addressOf, endpointOf, type SignIn, startHttpServer } from "@de-braighter/hexagon-rest";
import { authorityOf, openIdSignInOf, providerOf } from "@de-braighter/hexagon-security";
import { DatabaseKind, databaseOf } from "@de-braighter/hexagon-sql";
import { BrokerChoice, startArgumentsOf } from "./arguments.ts";
import { codeOf } from "./code.ts";
import { bearerOf, type InventedPersons, inventedPersonsOf } from "./invented-persons.ts";
import { drawnOf } from "./page.ts";
import { rolesByNameOf } from "./persons-file.ts";
import { servedApplicationOf } from "./weave.ts";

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
let persons: InventedPersons | undefined;
let signIn: SignIn | undefined;
const application = await (async () => {
  try {
    const provider = providerOf(process.env);
    signIn = provider === undefined ? undefined : await openIdSignInOf(provider);
    if (argumentsOrProblem.persons !== undefined) {
      if (signIn !== undefined) {
        throw new Error("Either persons sign in at a provider, or they are invented");
      }
      persons = inventedPersonsOf(rolesByNameOf(argumentsOrProblem.persons));
      signIn = persons.signIn;
      says("The persons are invented: whoever knows the key can be any of them");
    }
    if (argumentsOrProblem.mcp && provider !== undefined) {
      // Java takes an access token of the provider at the door; this build does not read such tokens yet.
      throw new Error("The Node.js build cannot serve agents with a sign-in at a provider yet");
    }
    const drawn = drawnOf(argumentsOrProblem.page);
    const database = databaseOf(process.env, provider !== undefined);
    says(
      database.kind === DatabaseKind.memory
        ? "The data lives in memory and is gone when the application ends"
        : "The data goes to PostgreSQL",
    );
    return await servedApplicationOf(
      argumentsOrProblem.weave,
      stdioBroker ?? memoryBrokerOf(),
      database,
      says,
      await codeOf(argumentsOrProblem.code),
      signIn,
      drawn,
      argumentsOrProblem.mcp ? [mcpDoorOf()] : [],
    );
  } catch (error) {
    says(error instanceof Error ? error.message : String(error));
    return process.exit(EXIT_ON_WRONG_FILES);
  }
})();
const server = await startHttpServer(
  endpointOf(application.servedByPath, application),
  argumentsOrProblem.port,
  signIn?.address === undefined ? undefined : authorityOf(signIn.address),
);
// The address where invented persons begin follows the address, as in the Java build's line.
process.stdout.write(
  `${LISTENING} ${addressOf(server)}${persons === undefined ? "" : ` ${persons.start}`}\n`,
);
if (argumentsOrProblem.mcp) {
  const how =
    persons === undefined
      ? ""
      : `, and act for a person with the header Authorization: ${bearerOf(persons, "NAME")}`;
  says(`Agents find their tools at ${addressOf(server).replace(/\/$/, "")}${MCP_PATH}${how}`);
}
// The test hears every subscription before the address, so it may publish as soon as it knows where to call.
stdioBroker?.open();
process.once("SIGTERM", () => {
  server.close();
  void application.close();
});

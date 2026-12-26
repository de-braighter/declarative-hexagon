#!/usr/bin/env node
import process from "node:process";
import { Raised } from "@de-braighter/hexagon-core";
import { type Log, logOf } from "./log.ts";
import { ownVersionOf } from "./own-version.ts";
import { packageOf, WrongPackage } from "./package-folder.ts";
import { type Running, runPackage } from "./running.ts";
import { logFormatOf, type Settings, settingsOf } from "./settings.ts";
import { unknownVariablesOf } from "./start-variables.ts";

/** How the process ends, as docs/running.md says. */
const Exit = { stopped: 0, couldNotRun: 1, wrong: 2, cutOff: 3 } as const;

/** The line a launcher waits for: it reads the address after the word. */
const LISTENING = "listening";

const USAGE = "Usage: hexagon-run <folder of a package>. The environment sets the rest, see docs/running.md";

const log: Log = logOf(logFormatOf(process.env), (line) => process.stderr.write(`${line}\n`));

// The modules of the application tell the operator of a failure by console.error, which belongs into the log too.
console.error = (failure: unknown): void =>
  failure instanceof Error ? log.error(failure.message, failure) : log.error(String(failure));

const settingsOrExit = (): Settings => {
  const read = settingsOf(process.env);
  if ("problems" in read) {
    log.error(["The environment is wrong:", ...read.problems.map((one) => `- ${one}`)].join("\n"));
    return process.exit(Exit.wrong);
  }
  for (const name of unknownVariablesOf(process.env)) {
    log.info(`${name} is no variable of an application, so it is not read`);
  }
  return read.settings;
};

const run = async (folder: string): Promise<void> => {
  const settings = settingsOrExit();
  let running: Running | undefined;
  let isStopping = false;
  const stop = async (): Promise<void> => {
    if (isStopping) {
      return;
    }
    isStopping = true;
    // A start may be cut off at any time: a migration happens completely or not at all.
    const isComplete = (await running?.stop()) ?? true;
    process.exit(isComplete ? Exit.stopped : Exit.cutOff);
  };
  process.on("SIGTERM", () => void stop());
  process.on("SIGINT", () => void stop());
  running = await runPackage(packageOf(folder, ownVersionOf()), settings, log);
  process.stdout.write(`${LISTENING} ${running.address}\n`);
};

const [folder, ...more] = process.argv.slice(2);
if (folder === undefined || more.length > 0) {
  log.error(USAGE);
  process.exit(Exit.wrong);
}
try {
  await run(folder);
} catch (error) {
  log.error(error instanceof Error ? error.message : String(error));
  process.exit(error instanceof WrongPackage || error instanceof Raised ? Exit.wrong : Exit.couldNotRun);
}

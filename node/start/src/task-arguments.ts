import { parseArgs } from "node:util";
import { codeProblemOf, USAGE } from "./arguments.ts";

/**
 * What the command does in place of a start: it checks the files, plays the scenarios of a file, or compares the
 * messages with those of another application.
 */
export interface TaskArguments {
  readonly weave: string;
  readonly code: readonly string[];
  /** The file of the scenarios. */
  readonly scenarios?: string;
  /** The weave file of an application that messages go to or come from. Without it and scenarios the files are checked. */
  readonly fits?: string;
}

/** The options that ask for a task in place of a start. */
const TASK_OPTIONS: ReadonlySet<string> = new Set(["--check", "--scenarios", "--fits"]);

/** Whether the command line asks for a task, which takes no option of a start, such as a port. */
export const asksForTask = (commandLine: readonly string[]): boolean =>
  commandLine.some((argument) => TASK_OPTIONS.has(argument.split("=", 1)[0] ?? ""));

/** The arguments of a task, or the text that tells the person what is wrong with them. */
export const taskArgumentsOf = (commandLine: readonly string[]): TaskArguments | string => {
  try {
    const { values } = parseArgs({
      args: [...commandLine],
      options: {
        weave: { type: "string" },
        code: { type: "string", multiple: true, default: [] },
        check: { type: "boolean", default: false },
        scenarios: { type: "string" },
        fits: { type: "string" },
      },
      strict: true,
    });
    const { weave, code, check, scenarios, fits } = values;
    if (weave === undefined || weave === "") {
      return `The weave file is missing.\n${USAGE}`;
    }
    if ([check, scenarios !== undefined, fits !== undefined].filter(Boolean).length > 1) {
      return `Either --check, --scenarios or --fits, one task at a time.\n${USAGE}`;
    }
    return (
      codeProblemOf(code) ?? {
        weave,
        code,
        ...(scenarios === undefined ? {} : { scenarios }),
        ...(fits === undefined ? {} : { fits }),
      }
    );
  } catch (error) {
    return `${String(error instanceof Error ? error.message : error)}\n${USAGE}`;
  }
};

import { parseArgs } from "node:util";
import { codeProblemOf, USAGE } from "./arguments.ts";

/** What the command does in place of a start: it checks the files, or plays the scenarios of a file. */
export interface TaskArguments {
  readonly weave: string;
  readonly code: readonly string[];
  /** The file of the scenarios; without one the files are checked. */
  readonly scenarios?: string;
}

/** The options that ask for a task in place of a start. */
const TASK_OPTIONS: ReadonlySet<string> = new Set(["--check", "--scenarios"]);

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
      },
      strict: true,
    });
    const { weave, code, check, scenarios } = values;
    if (weave === undefined || weave === "") {
      return `The weave file is missing.\n${USAGE}`;
    }
    if (check && scenarios !== undefined) {
      return `Either --check or --scenarios, one task at a time.\n${USAGE}`;
    }
    return codeProblemOf(code) ?? { weave, code, ...(scenarios === undefined ? {} : { scenarios }) };
  } catch (error) {
    return `${String(error instanceof Error ? error.message : error)}\n${USAGE}`;
  }
};

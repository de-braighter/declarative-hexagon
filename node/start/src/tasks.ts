import { checkWeave } from "./checked-weave.ts";
import { playedScenariosOf, type ScenarioResult } from "./scenarios/played-scenarios.ts";
import type { TaskArguments } from "./task-arguments.ts";

/** What a task of the command says, and whether everything is right. */
export interface TaskReport {
  readonly isRight: boolean;
  readonly lines: readonly string[];
}

/** Does the task: checks the files, or plays the scenarios. Throws what is wrong with the files. */
export const taskReportOf = ({ weave, code, scenarios }: TaskArguments): Promise<TaskReport> =>
  scenarios === undefined ? checkReportOf(weave, code) : scenarioReportOf(scenarios, weave, code);

/** What the command says of the files alone, in the words of Java's Start --check. Throws what is wrong with them. */
const checkReportOf = async (weave: string, code: readonly string[]): Promise<TaskReport> => {
  await checkWeave({ weave, code });
  return { isRight: true, lines: [`${weave}: no mistakes found`] };
};

/** What the command says of the scenarios, a line for each, in the words of Java's Start --scenarios. */
const scenarioReportOf = async (
  scenarios: string,
  weave: string,
  code: readonly string[],
): Promise<TaskReport> => {
  const results = await playedScenariosOf({ scenarios, weave, code });
  return { isRight: results.every((result) => result.failure === undefined), lines: results.map(lineOf) };
};

const lineOf = ({ scenario, failure }: ScenarioResult): string =>
  failure === undefined ? `ok      ${scenario}` : `FAILED  ${scenario}: ${failure}`;

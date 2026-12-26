import { agreementOf, describe, type Side } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { compileRules } from "@de-braighter/hexagon-rules";
import { checkWeave } from "./checked-weave.ts";
import { playedScenariosOf, type ScenarioResult } from "./scenarios/played-scenarios.ts";
import type { TaskArguments } from "./task-arguments.ts";

/** What a task of the command says, and whether everything is right. */
export interface TaskReport {
  readonly isRight: boolean;
  readonly lines: readonly string[];
}

/** Does the task: checks the files, plays the scenarios, or compares two applications. Throws what is wrong with the files. */
export const taskReportOf = async ({ weave, code, scenarios, fits }: TaskArguments): Promise<TaskReport> => {
  if (fits !== undefined) {
    return agreementReportOf(weave, fits);
  }
  return scenarios === undefined ? checkReportOf(weave, code) : scenarioReportOf(scenarios, weave, code);
};

/** Whether two applications mean the same by the messages between them, in the words of Java's Start --fits. */
const agreementReportOf = (weave: string, other: string): TaskReport => {
  const { shared, problems } = agreementOf(sideOf(weave), sideOf(other));
  return problems.length > 0
    ? { isRight: false, lines: problems }
    : { isRight: true, lines: [`${weave} and ${other} agree on ${shared.join(", ")}`] };
};

const sideOf = (weave: string): Side => ({
  name: weave,
  description: describe(diskFileOf(weave), compileRules),
});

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

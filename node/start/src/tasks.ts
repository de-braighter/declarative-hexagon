import { checkWeave } from "./checked-weave.ts";
import { playedScenariosOf, type ScenarioResult } from "./scenarios/played-scenarios.ts";

/** What a task of the command says, and whether everything is right. */
export interface TaskReport {
  readonly isRight: boolean;
  readonly lines: readonly string[];
}

/** What the command says of the files alone, in the words of Java's Start --check. Throws what is wrong with them. */
export const checkReportOf = async (weave: string, code: readonly string[]): Promise<TaskReport> => {
  await checkWeave({ weave, code });
  return { isRight: true, lines: [`${weave}: no mistakes found`] };
};

/** What the command says of the scenarios, a line for each, in the words of Java's Start --scenarios. */
export const scenarioReportOf = async (
  scenarios: string,
  weave: string,
  code: readonly string[],
): Promise<TaskReport> => {
  const results = await playedScenariosOf({ scenarios, weave, code });
  return { isRight: results.every((result) => result.failure === undefined), lines: results.map(lineOf) };
};

const lineOf = ({ scenario, failure }: ScenarioResult): string =>
  failure === undefined ? `ok      ${scenario}` : `FAILED  ${scenario}: ${failure}`;

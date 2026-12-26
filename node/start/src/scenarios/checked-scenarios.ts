import { type JsonObject, type Resource, segmentOf } from "@de-braighter/hexagon-core";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { raise } from "../checked-application.ts";
import type { RolesByName } from "../persons-file.ts";
import type { ScenarioFile } from "./scenario-file.ts";
import { nameOfStep, type Step } from "./step.ts";
import { stepReadingOf } from "./step-reading.ts";

/** A scenario whose names all exist. */
export interface Scenario {
  readonly name: string;
  readonly steps: readonly Step[];
}

const NOBODY: RolesByName = new Map();

/** The scenarios of the file. Throws every wrong name of all of them together, so none runs beside a mistake. */
export const scenariosOf = (
  { file, stepsByScenario, persons = NOBODY }: ScenarioFile,
  resources: ReadonlyMap<string, Resource>,
): readonly Scenario[] => {
  const problems: string[] = [];
  const scenarios = [...stepsByScenario].map(([name, says]) => {
    const reading = scenarioReadingOf(says, resources, persons);
    problems.push(...reading.problems.map((problem) => `${name}: ${problem}`));
    return { name, steps: reading.steps };
  });
  raise(file, problems);
  raise(file, unofferedProblemsOf(scenarios));
  return scenarios;
};

interface ScenarioReading {
  readonly steps: readonly Step[];
  readonly problems: readonly string[];
}

const scenarioReadingOf = (
  says: readonly JsonObject[],
  resources: ReadonlyMap<string, Resource>,
  persons: RolesByName,
): ScenarioReading => {
  const pathsByItem = new Map<string, string>();
  const steps: Step[] = [];
  const problems: string[] = [];
  for (const [index, one] of says.entries()) {
    const position = index + 1;
    const reading = stepReadingOf(one, position, { resources, persons, pathsByItem });
    problems.push(...reading.problems.map((problem) => `step ${position}: ${problem}`));
    if (reading.step !== undefined) {
      steps.push(reading.step);
      nameItem(reading.step, pathsByItem);
    }
  }
  return { steps, problems };
};

const nameItem = ({ newName, resource }: Step, pathsByItem: Map<string, string>): void => {
  if (newName !== undefined) {
    pathsByItem.set(newName, resource.path);
  }
};

/** When nobody may do it at all, a refusal says nothing about the person. */
const unofferedProblemsOf = (scenarios: readonly Scenario[]): readonly string[] => {
  const steps = scenarios.flatMap((scenario) => scenario.steps);
  const done = new Set(steps.filter((step) => !isAboutPerson(step)).map(callNameOf));
  return scenarios.flatMap(({ name, steps: ofScenario }) =>
    ofScenario
      .filter((step) => isAboutPerson(step) && !done.has(callNameOf(step)))
      .map((step) => `${name}: ${nameOfStep(step)}: no scenario has a person who may do this`),
  );
};

const callNameOf = ({ operation, resource }: Step): string => `${segmentOf(operation)} ${resource.path}`;

const isAboutPerson = ({ refusal }: Step): boolean =>
  refusal?.status === HttpStatus.unauthorized || refusal?.status === HttpStatus.forbidden;

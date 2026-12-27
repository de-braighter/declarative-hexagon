import { dirname, resolve } from "node:path";
import {
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  SCENARIOS,
  textAt,
  yamlOf,
} from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { judgeOfSchema, PathStyle } from "@de-braighter/hexagon-schemas";
import scenariosSchema from "../../../../schema/scenarios.schema.json" with { type: "json" };
import { raise } from "../checked-application.ts";
import { type RolesByName, rolesByNameOf } from "../persons-file.ts";

/** A file that says what people do with an application, and what must come of it. */
export interface ScenarioFile {
  readonly file: string;
  /** What each step says, by the name of its scenario, in the order of the file. */
  readonly stepsByScenario: ReadonlyMap<string, readonly JsonObject[]>;
  /** Who the scenarios speak of, or undefined where nobody signs in. */
  readonly persons?: RolesByName;
}

const judgeOfFile = judgeOfSchema(scenariosSchema, PathStyle.legacy);

/** Reads the file, and throws where it does not have the form of its schema. */
export const scenarioFileOf = (file: string): ScenarioFile => {
  const tree = yamlOf(diskFileOf(file), SCENARIOS);
  raise(file, [...new Set(judgeOfFile(tree).map((mistake) => mistake.message))].sort());
  const scenarios = membersOf(memberOf(tree, "scenarios"));
  const stepsByScenario = new Map(scenarios.map(([name, steps]) => [name, stepsOf(steps)]));
  if (memberOf(tree, "persons") === undefined) {
    return { file, stepsByScenario };
  }
  const persons = rolesByNameOf(resolve(dirname(file), textAt(tree, "persons")));
  return { file, stepsByScenario, persons };
};

/** The schema has judged each scenario as a list of objects before. */
const stepsOf = (steps: Json): readonly JsonObject[] => steps as readonly JsonObject[];

import { copyFileSync, mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
import { playedScenariosOf } from "../src/index.ts";

export const EXAMPLES = fileURLToPath(new URL("../../../example/", import.meta.url));

/** The text with its part replaced; a text without the part would test nothing. */
export const replacedIn = (text: string, part: string, replacement: string): string => {
  if (!text.includes(part)) {
    throw new Error(`The example no longer holds ${part}`);
  }
  return text.replace(part, () => replacement);
};

/** A copy of the tasks in a folder of its own, with one part of the contract and one of the weave file replaced. */
export const changedTasksOf = (
  contract: readonly [string, string],
  weave: readonly [string, string] = ["", ""],
): string => {
  const folder = mkdtempSync(join(tmpdir(), "tasks-"));
  const textOf = (name: string): string => readFileSync(join(EXAMPLES, "tasks", name), "utf8");
  writeFileSync(join(folder, "openapi.yaml"), replacedIn(textOf("openapi.yaml"), ...contract));
  writeFileSync(join(folder, "weave.yaml"), replacedIn(textOf("weave.yaml"), ...weave));
  return join(folder, "weave.yaml");
};

/** A file with these steps as its only scenario, beside the persons of the expenses and one more of the staff. */
export const scenarioFileWith = (...steps: readonly string[]): string => {
  const folder = mkdtempSync(join(tmpdir(), "scenarios-"));
  const persons = join(folder, "persons.yaml");
  copyFileSync(join(EXAMPLES, "expenses/persons.yaml"), persons);
  writeFileSync(persons, `${readFileSync(persons, "utf8")}Pia: [STAFF]\n`);
  const lines = steps.map((step) => `    - ${step}\n`).join("");
  const file = join(folder, "scenarios.yaml");
  writeFileSync(file, `persons: persons.yaml\nscenarios:\n  one:\n${lines}`);
  return file;
};

/** The failure of the only scenario with these steps, or undefined. */
export const failureOf = async (weave: string, ...steps: readonly string[]): Promise<string | undefined> => {
  const [result] = await playedScenariosOf({ scenarios: scenarioFileWith(...steps), weave });
  return result?.failure;
};

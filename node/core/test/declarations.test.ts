import { deepStrictEqual } from "node:assert";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { compileRules } from "@de-braighter/hexagon-rules";
import { declarationsOf, modelOf, Refused, Unreadable } from "../src/index.ts";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "../../..");
const CASES = join(ROOT, "conformance/declarations");

interface DeclarationsCase {
  readonly name: string;
  readonly input: { readonly weave: string };
  readonly answer: string;
}

const jsonOf = (file: string): unknown => JSON.parse(readFileSync(file, "utf8"));

const casesOf = (): readonly DeclarationsCase[] => {
  const cases: unknown = jsonOf(join(CASES, "cases.json"));
  // The cases are a file of this repository, which the Java build checks the same way.
  return (cases as { cases: DeclarationsCase[] }).cases;
};

/** The model and the sorted problems, or that the weave file is refused for its form. */
const answerOf = (weave: string): unknown => {
  try {
    const declarations = declarationsOf(weave, compileRules);
    const problems = declarations.problems.map((problem) => problem.replaceAll(`${ROOT}/`, "")).sort();
    return { model: modelOf(declarations, dirname(weave)), problems };
  } catch (error) {
    if (error instanceof Refused || error instanceof Unreadable) {
      return { refused: true };
    }
    throw error;
  }
};

describe("every build reads the declarations alike", () => {
  for (const testCase of casesOf()) {
    it(testCase.name, () => {
      const weave = join(ROOT, testCase.input.weave);
      deepStrictEqual(answerOf(weave), jsonOf(join(CASES, testCase.answer)));
    });
  }
});

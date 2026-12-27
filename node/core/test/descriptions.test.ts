import { deepStrictEqual } from "node:assert";
import { readFileSync } from "node:fs";
import { dirname, join, relative, resolve } from "node:path";
import { describe as group, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { compileRules } from "@de-braighter/hexagon-rules";
import { type Description, describe, optionalOf, Raised, requiredOf } from "../src/index.ts";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "../../..");
const CASES = join(ROOT, "conformance/descriptions");

interface DescriptionCase {
  readonly name: string;
  readonly input: { readonly weave: string };
  readonly answer: string;
}

const jsonOf = (file: string): unknown => JSON.parse(readFileSync(file, "utf8"));

const casesOf = (): readonly DescriptionCase[] => {
  const cases: unknown = jsonOf(join(CASES, "cases.json"));
  // The cases are a file of this repository, which the Java build checks the same way.
  return (cases as { cases: DescriptionCase[] }).cases;
};

const sorted = (texts: Iterable<string>): string[] => [...texts].sort();

const modelOf = (description: Description): unknown => ({
  calls: sorted(description.calls),
  sends: sorted(description.sends),
  needs: [...description.needs]
    .sort((one, other) => (`${one.address}\u0000${one.by}` < `${other.address}\u0000${other.by}` ? -1 : 1))
    .map((need) => ({
      address: need.address,
      by: need.by,
      call: need.call,
      explicit: need.explicit ?? null,
    })),
  wired: sorted(description.wired),
  hidden: sorted(description.hidden),
  open: sorted(description.open),
  required: requiredOf(description),
  optional: optionalOf(description),
});

/** The description, or the file whose problems were raised first and its sorted problems. */
const answerOf = (weave: string): unknown => {
  try {
    return { description: modelOf(describe(diskFileOf(weave), compileRules)) };
  } catch (error) {
    if (error instanceof Raised) {
      const problems = error.problems.map((problem) => problem.replaceAll(`${ROOT}/`, ""));
      return { raised: { file: relative(ROOT, error.file), problems: sorted(problems) } };
    }
    throw error;
  }
};

group("every build describes an application alike", () => {
  for (const testCase of casesOf()) {
    it(testCase.name, () => {
      deepStrictEqual(answerOf(join(ROOT, testCase.input.weave)), jsonOf(join(CASES, testCase.answer)));
    });
  }
});

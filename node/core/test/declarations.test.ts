import { deepStrictEqual, ok } from "node:assert";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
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
    const declarations = declarationsOf(diskFileOf(weave), compileRules);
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

const WEAVE_WITH_A_RULE = `
openapi: openapi.yaml
resources:
  /expenses:
    state: status
    actions: { approve: { from: open, to: approved }, pay: { from: approved, to: paid } }
    hooks: { usecase.beforeApprove: small }
    ruleBindings:
      small:
        rule: small
        inputs: { lines: stored.lines, reason: input.reason }
        refusal: { property: reason, message: Too much }
        checks: [ { stored: {}, input: {}, allowed: false } ]
  /policies: {}
`;

it("a rule on an action has the right form, and without the package of the rules it is refused by name", () => {
  const folder = mkdtempSync(join(tmpdir(), "weave-"));
  const contract = readFileSync(join(ROOT, "example/expenses/openapi.yaml"), "utf8");
  const amount = "        amount: { type: number, exclusiveMinimum: 0 }\n";
  ok(contract.includes(amount));
  const list = "        lines: { type: array, items: { type: object } }\n";
  writeFileSync(join(folder, "openapi.yaml"), contract.replace(amount, amount + list));
  writeFileSync(join(folder, "weave.yaml"), WEAVE_WITH_A_RULE);
  deepStrictEqual(declarationsOf(diskFileOf(join(folder, "weave.yaml"))).problems, [
    "/expenses: rule binding 'small' needs the package of the rules",
  ]);
});

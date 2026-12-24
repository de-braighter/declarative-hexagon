import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  type Answer,
  AnswerKind,
  answerOf,
  canonicalTextOf,
  isRefusal,
  type Plan,
  plansOf,
} from "../src/index.ts";
import { casesOf, exampleSchemas, librariesOf, linesOf, type SharedCase } from "./shared-cases.ts";

const plansByLibrary = new Map<string, ReadonlyMap<string, Plan>>();
const schemas = exampleSchemas();
for (const [library, document] of librariesOf()) {
  const plans = plansOf(document, schemas);
  if (!isRefusal(plans)) {
    plansByLibrary.set(library, plans);
  }
}

const outcomeOf = (answer: Answer): string =>
  answer.kind === AnswerKind.value ? canonicalTextOf(answer.value) : `invalid at ${answer.stage}`;

const expectedOf = (shared: SharedCase): string | null =>
  shared.invalid === null ? shared.expected : `invalid at ${shared.invalid}`;

function checkCase(shared: SharedCase): void {
  const plan = plansByLibrary.get(shared.library)?.get(shared.rule);
  assert.ok(plan, `the rule ${shared.library}.${shared.rule} compiles`);
  assert.equal(outcomeOf(answerOf(plan, shared.facts)), expectedOf(shared), shared.label);
}

describe("the shared cases of the rules", () => {
  it("compiles every library", () => {
    assert.deepEqual([...plansByLibrary.keys()].sort(), [
      "collections",
      "credit",
      "creditAtEnd",
      "creditBalance",
      "creditBoth",
      "creditDue",
      "creditEven",
      "creditLimits",
      "creditMonthly",
      "operations",
      "renewal",
      "renewal15",
      "renewal20",
      "rules",
      "versions",
    ]);
  });

  it("answers the 2,784 exploration cases", () => {
    const cases = casesOf("cases.jsonl");
    assert.equal(cases.length, 2784);
    cases.forEach(checkCase);
  });

  it("answers the 1,034 checks", () => {
    const cases = casesOf("checks.jsonl");
    assert.equal(cases.length, 1034);
    cases.forEach(checkCase);
  });

  it("refuses the 10 invalid documents when they are compiled", () => {
    const lines = linesOf("invalid.jsonl");
    assert.equal(lines.length, 10);
    for (const line of lines) {
      const row = JSON.parse(line);
      const plans = plansOf(row.document);
      assert.ok(isRefusal(plans), row.label);
      assert.equal(plans.stage, row.invalid, row.label);
    }
  });
});

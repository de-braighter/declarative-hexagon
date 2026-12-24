import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  type Answer,
  AnswerKind,
  answerOf,
  canonicalOf,
  isRefusal,
  type Plan,
  plansOf,
} from "../src/index.ts";
import { casesOf, librariesOf, linesOf, NEEDS_OPENAPI, type SharedCase } from "./shared-cases.ts";

const plansByLibrary = new Map<string, ReadonlyMap<string, Plan>>();
for (const [library, document] of librariesOf()) {
  const plans = NEEDS_OPENAPI.has(library) ? null : plansOf(document);
  if (plans !== null && !isRefusal(plans)) {
    plansByLibrary.set(library, plans);
  }
}

const outcomeOf = (answer: Answer): string =>
  answer.kind === AnswerKind.value ? JSON.stringify(canonicalOf(answer.value)) : `invalid at ${answer.stage}`;

const expectedOf = (shared: SharedCase): string | null =>
  shared.invalid === null ? shared.expected : `invalid at ${shared.invalid}`;

function checkCase(shared: SharedCase): void {
  const plan = plansByLibrary.get(shared.library)?.get(shared.rule);
  assert.ok(plan, `the rule ${shared.library}.${shared.rule} compiles`);
  assert.equal(outcomeOf(answerOf(plan, shared.facts)), expectedOf(shared), shared.label);
}

const readable = (cases: readonly SharedCase[]): readonly SharedCase[] =>
  cases.filter((shared) => !NEEDS_OPENAPI.has(shared.library));

describe("the shared cases of the rules", () => {
  it("compiles every library that needs no OpenAPI", () => {
    assert.deepEqual([...plansByLibrary.keys()].sort(), [
      "credit",
      "creditAtEnd",
      "creditBalance",
      "creditBoth",
      "creditDue",
      "creditEven",
      "creditLimits",
      "creditMonthly",
      "operations",
      "rules",
      "versions",
    ]);
  });

  it("answers the 2,036 exploration cases that need no OpenAPI", () => {
    const cases = readable(casesOf("cases.jsonl"));
    assert.equal(cases.length, 2036);
    cases.forEach(checkCase);
  });

  it("answers the 1,027 checks that need no OpenAPI", () => {
    const cases = readable(casesOf("checks.jsonl"));
    assert.equal(cases.length, 1027);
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

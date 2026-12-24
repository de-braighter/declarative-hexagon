import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { generatedDifferencesOf, linesOf, renewalDifferencesOf } from "./composition-cases.ts";

const GENERATED_COMPOSITIONS = 1724;
const RENEWAL_COMPOSITIONS = 5760;

describe("the shared cases of compositions", () => {
  it("answers each generated composition as the oracle of COMPOSITIONS.md", () => {
    const lines = linesOf("compositions.jsonl");
    assert.equal(lines.length, GENERATED_COMPOSITIONS);
    assert.deepEqual(generatedDifferencesOf(lines), []);
  });

  it("answers each composition of the renewal example as Java does", () => {
    const lines = linesOf("composition-renewal.jsonl");
    assert.equal(lines.length, RENEWAL_COMPOSITIONS);
    assert.deepEqual(renewalDifferencesOf(lines), []);
  });
});

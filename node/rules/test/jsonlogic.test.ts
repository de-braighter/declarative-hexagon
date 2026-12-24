import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { jsonLogicDifferencesOf } from "./jsonlogic-cases.ts";
import { linesOf } from "./shared-cases.ts";

const JSONLOGIC_LINES = 4110;
const FINDING_LINES = 12;

describe("the shared cases of JsonLogic", () => {
  it("answers each line of jsonlogic.jsonl as Java's provider wrote it", () => {
    const lines = linesOf("jsonlogic.jsonl");
    assert.equal(lines.length, JSONLOGIC_LINES);
    assert.deepEqual(jsonLogicDifferencesOf(lines), []);
  });

  it("answers each line of jsonlogic-findings.jsonl as Java's provider wrote it", () => {
    const lines = linesOf("jsonlogic-findings.jsonl");
    assert.equal(lines.length, FINDING_LINES);
    assert.deepEqual(jsonLogicDifferencesOf(lines), []);
  });
});

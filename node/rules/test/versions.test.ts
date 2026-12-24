import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { linesOf } from "./shared-cases.ts";
import { versionDifferencesOf } from "./version-cases.ts";

const VERSION_LINES = 1657;
const CONTRACT_LINES = 602;

describe("the shared cases of versions and pins", () => {
  it("answers each generated line as the oracle of VERSIONS.md", () => {
    const lines = linesOf("versions.jsonl");
    assert.equal(lines.length, VERSION_LINES);
    assert.deepEqual(versionDifferencesOf(lines), []);
  });

  it("answers the contracts and the example as Java's interpreter wrote them", () => {
    const lines = linesOf("version-contracts.jsonl");
    assert.equal(lines.length, CONTRACT_LINES);
    assert.deepEqual(versionDifferencesOf(lines), []);
  });
});

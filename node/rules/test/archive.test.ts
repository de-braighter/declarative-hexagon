import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { archiveDifferencesOf } from "./archive-cases.ts";
import { linesOf } from "./shared-cases.ts";

const ARCHIVE_LINES = 1267;

describe("the shared cases of the decision archive", () => {
  it("answers each line of archive.jsonl as the line states", () => {
    const lines = linesOf("archive.jsonl");
    assert.equal(lines.length, ARCHIVE_LINES);
    assert.deepEqual(archiveDifferencesOf(lines), []);
  });
});

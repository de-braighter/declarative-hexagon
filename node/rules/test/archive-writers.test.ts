import assert from "node:assert/strict";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { Worker } from "node:worker_threads";
import { linesOf } from "./shared-cases.ts";

const FOLDERS = 100;
const WRITER = new URL("./archive-writer.ts", import.meta.url);

/** The answers of one writer, which records the decision of the line into each folder. */
function answersOf(line: string, folders: readonly string[], barrier: SharedArrayBuffer): Promise<string[]> {
  const worker = new Worker(WRITER, { workerData: { line, folders, barrier } });
  return new Promise((resolve, reject) => {
    worker.once("message", resolve);
    worker.once("error", reject);
    worker.once("exit", (code) => reject(new Error(`the writer ended with ${code} before it answered`)));
  });
}

describe("two writers of one process (ARCHIVE.md Amendment 3, F10)", () => {
  it("record the same decision into the same folders, and each gets its identifier", async () => {
    const [line] = linesOf("archive.jsonl");
    assert.ok(line !== undefined);
    const root = mkdtempSync(join(tmpdir(), "writers-"));
    const folders = Array.from({ length: FOLDERS }, (_, index) => join(root, String(index)));
    const barrier = new SharedArrayBuffer(Int32Array.BYTES_PER_ELEMENT);
    try {
      const [first, second] = await Promise.all([
        answersOf(line, folders, barrier),
        answersOf(line, folders, barrier),
      ]);
      const evidence = JSON.parse(line).evidence as string;
      assert.deepEqual([...(first ?? []), ...(second ?? [])], Array(2 * FOLDERS).fill(evidence));
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });
});

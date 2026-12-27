import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { dispositionOf } from "../../src/documents/file-name.ts";

interface Case {
  readonly title: string;
  readonly extension: string;
  readonly disposition: string;
}

// The shared names of files, which the Java build answers too.
const file = new URL("../../../../conformance/documents/file-names.json", import.meta.url);
const cases = JSON.parse(readFileSync(file, "utf8")) as readonly Case[];

describe("the name of the file of a document", () => {
  for (const { title, extension, disposition } of cases) {
    it(JSON.stringify(title), () => {
      assert.equal(dispositionOf(title, extension), disposition);
    });
  }
});

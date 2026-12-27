import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { startArgumentsOf } from "../src/arguments.ts";
import { drawnOf } from "../src/page.ts";

/** Any file that exists stands in for a weave file, since the arguments do not read it. */
const WEAVE = fileURLToPath(import.meta.url);

describe("the page of the start", () => {
  it("takes the folder of another page, which is judged only at the start", () => {
    assert.deepEqual(startArgumentsOf(["--weave", WEAVE, "--page", "missing"]), {
      weave: WEAVE,
      port: 0,
      broker: "memory",
      code: [],
      mcp: false,
      page: "missing",
    });
  });

  it("takes the first folder that is named, as Java does", () => {
    const named = startArgumentsOf(["--weave", WEAVE, "--page", "first", "--page", "second"]);
    assert.equal(typeof named === "string" ? named : named.page, "first");
  });

  it("reads the working folder for an empty text, as Java's Path does", () => {
    const folder = mkdtempSync(join(tmpdir(), "page-"));
    writeFileSync(join(folder, "index.html"), "<!doctype html>");
    writeFileSync(join(folder, "notes.weird"), "x");
    const working = process.cwd();
    process.chdir(folder);
    try {
      assert.throws(() => drawnOf(diskFileOf("")), { message: ": notes.weird is no file of a page" });
    } finally {
      process.chdir(working);
    }
  });

  it("draws the own page without a folder", () => {
    assert.ok(drawnOf(undefined).has("ui.js"));
  });

  it("serves the files of another page in place of the own ones", () => {
    const folder = mkdtempSync(join(tmpdir(), "page-"));
    writeFileSync(join(folder, "index.html"), "<!doctype html>");
    assert.deepEqual([...drawnOf(diskFileOf(folder)).keys()], [""]);
  });

  it("refuses a folder that is none, in the words of the page", () => {
    assert.throws(
      () => drawnOf(diskFileOf(join(tmpdir(), "no-such-page-folder"))),
      /is no folder|does not exist|no page/,
    );
  });
});

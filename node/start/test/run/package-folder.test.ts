import assert from "node:assert/strict";
import { symlinkSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { packageOf } from "../../src/run/package-folder.ts";
import { type Files, folderOf, NOTES } from "./packages.ts";

const BUILD = "0.2.10";

/** The notes as a part below /inside of an application that has nothing else. */
const NESTED: Files = {
  "package.yaml": NOTES["package.yaml"] ?? "",
  "weave.yaml": "parts:\n  inside: { use: notes/weave.yaml, at: /inside }\n",
  "notes/weave.yaml": NOTES["weave.yaml"] ?? "",
  "notes/openapi.yaml": NOTES["openapi.yaml"] ?? "",
  "notes/hooks.ts": NOTES["hooks.js"] ?? "",
};

describe("packageOf", () => {
  it("finds the hooks beside the weave file, and no page where there is none", () => {
    const folder = folderOf(NOTES);
    const found = packageOf(folder, BUILD);
    assert.deepEqual(found.code, [join(folder, "hooks.js")]);
    assert.equal(found.page, undefined);
  });

  it("finds the hooks of a part beside the weave file of the part", () => {
    const folder = folderOf(NESTED);
    assert.deepEqual(packageOf(folder, BUILD).code, [`inside=${join(folder, "notes/hooks.ts")}`]);
  });

  it("finds the page in its folder", () => {
    const folder = folderOf({ ...NOTES, "page/index.html": "<!doctype html><title>Notes</title>" });
    assert.equal(packageOf(folder, BUILD).page, join(folder, "page"));
  });
});

describe("packageOf with a mistake", () => {
  const refuses = (files: Files, words: RegExp): void => {
    assert.throws(() => packageOf(folderOf(files), BUILD), { name: "WrongPackage", message: words });
  };

  it("refuses a folder that is not there", () => {
    assert.throws(() => packageOf("/nowhere", BUILD), /there is no such folder/);
  });

  it("refuses a folder without a package.yaml or a weave.yaml", () => {
    refuses({}, /package\.yaml is missing/);
    refuses({ "package.yaml": NOTES["package.yaml"] ?? "" }, /weave\.yaml is missing/);
  });

  it("refuses two files of hooks for one weave file", () => {
    refuses({ ...NOTES, "hooks.ts": "export const hooks = {};" }, /hooks\.ts and hooks\.js are both there/);
  });

  it("refuses a page without an index.html", () => {
    refuses({ ...NOTES, "page/other.html": "<!doctype html>" }, /index\.html/);
  });

  it("refuses a part outside of the package, also behind a link", () => {
    const outside = folderOf(NOTES);
    const folder = folderOf({
      ...NESTED,
      "weave.yaml": "parts:\n  other: { use: other/weave.yaml, at: /other }\n",
    });
    symlinkSync(outside, join(folder, "other"));
    assert.throws(() => packageOf(folder, BUILD), /part other lies outside of the package/);
  });
});

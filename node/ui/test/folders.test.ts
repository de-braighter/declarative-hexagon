import { deepStrictEqual } from "node:assert";
import { createHash } from "node:crypto";
import { readFileSync, realpathSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { START } from "../src/index.ts";
import { pageOfFolder } from "../src/page-folder.ts";
import { type FolderCase, folderOf } from "./case-folder.ts";
import { ROOT } from "./case-weave.ts";

const CASES = join(ROOT, "conformance/ui");

/** The folder of a case stands as this in a problem, since its place differs per run. */
const FOLDER = "<folder>";

// The cases are a file of this repository, which the Java build reads the same way.
const cases = (JSON.parse(readFileSync(join(CASES, "folders.json"), "utf8")) as { cases: FolderCase[] })
  .cases;

/** A file as the answers show it: its path, its type and the hash of its content. */
const shownFileOf = ([path, file]: [string, { contentType: string; content: Uint8Array }]): [
  string,
  unknown,
] => [
  START + path,
  { sha256: createHash("sha256").update(file.content).digest("hex"), type: file.contentType },
];

/** What the build takes of the folder of a case, in the form of the answers that Java writes. */
const answerOf = (testCase: FolderCase): unknown => {
  // Java names the folder by its real path, so the case does too.
  const folder = realpathSync(folderOf(testCase.files));
  const page = pageOfFolder(folder);
  if ("problem" in page) {
    return { problem: page.problem.replaceAll(folder, FOLDER) };
  }
  const shown = [...page.drawn].map(shownFileOf);
  return {
    files: Object.fromEntries(shown.sort(([one], [other]) => (String(one) < String(other) ? -1 : 1))),
  };
};

describe("the shared cases of another page", () => {
  for (const testCase of cases) {
    it(testCase.name, () => {
      const answer = JSON.parse(readFileSync(join(CASES, `answers/folder-${testCase.name}.json`), "utf8"));
      deepStrictEqual(answerOf(testCase), answer);
    });
  }
});

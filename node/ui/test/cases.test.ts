import { deepStrictEqual, strictEqual } from "node:assert";
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { declarationsOf } from "@de-braighter/hexagon-core";
import { compileRules } from "@de-braighter/hexagon-rules";
import { ownPage, pageFilesOf, START, VIEW } from "../src/index.ts";
import { ROOT, type UiCase, weaveOf } from "./case-weave.ts";

const CASES = join(ROOT, "conformance/ui");

const jsonOf = (file: string): unknown => JSON.parse(readFileSync(file, "utf8"));

const casesOf = (): readonly UiCase[] =>
  ["cases.json", "generated.json", "layout.json", "words.json"]
    .map((file) => join(CASES, file))
    .filter((file) => existsSync(file))
    // The cases are files of this repository, which the Java build reads the same way.
    .flatMap((file) => (jsonOf(file) as { cases: UiCase[] }).cases);

const DRAWN = ownPage();

describe("every build draws the view alike", () => {
  for (const testCase of casesOf()) {
    it(testCase.name, () => {
      const declarations = declarationsOf(weaveOf(testCase.input), compileRules);
      deepStrictEqual(declarations.problems, [], "a case is about the page, so its files must read");
      const { files, problems } = pageFilesOf(declarations, DRAWN);
      const answer = { files: [...files.keys()].sort(), problems };
      deepStrictEqual(answer, jsonOf(join(CASES, `answers/${testCase.name}.json`)));
      const view = files.get(START + VIEW);
      if (problems.length === 0 && view !== undefined && "content" in view) {
        const expected = readFileSync(join(CASES, `answers/${testCase.name}.app.json`), "utf8");
        strictEqual(new TextDecoder().decode(view.content), expected);
      }
    });
  }
});

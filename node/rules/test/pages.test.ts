import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { pageDifferencesOf, pagesText } from "./page-cases.ts";

const SHARED_PAGES = 156;

describe("the shared cases of folds over pages and their checkpoints", () => {
  it("answers each call as Java does, checkpoint texts included", () => {
    const text = pagesText();
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, SHARED_PAGES);
    assert.deepEqual(pageDifferencesOf(text), []);
  });
});

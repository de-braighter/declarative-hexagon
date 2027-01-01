import assert from "node:assert/strict";
import { describe, it } from "node:test";
import {
  boundsText,
  datesText,
  differencesOf,
  documentsText,
  frozenBoundsHashOf,
  frozenHashOf,
  generatedText,
  hashOf,
  schemasText,
} from "./generated-cases.ts";

const GENERATED_CASES = 5000;
const SHARED_DATES = 55;
const frozenHash = frozenHashOf();

// The cases must not run before LAWS.md freezes them (section 4), so the test waits for the amendment.
describe("the generated cases of the rules", { skip: frozenHash === null ? "not frozen yet" : false }, () => {
  const text = generatedText();

  it("reads the file that the amendment froze", () => {
    assert.equal(hashOf(text), frozenHash);
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, GENERATED_CASES);
  });

  it("answers every generated case as the oracle does, each within its time", () => {
    assert.deepEqual(differencesOf(text), []);
  });
});

const BOUNDS_CASES = 352;
const frozenBoundsHash = frozenBoundsHashOf();

// The cases of the bounds must not run before BOUNDS.md freezes them (section 4).
const boundsSkip = frozenBoundsHash === null ? "not frozen yet" : false;

describe("the cases of the bounds of work", { skip: boundsSkip }, () => {
  const text = boundsText();

  it("reads the file that the amendment froze", () => {
    assert.equal(hashOf(text), frozenBoundsHash);
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, BOUNDS_CASES);
  });

  it("answers every case of the bounds as the oracle does, each within its time", () => {
    assert.deepEqual(differencesOf(text), []);
  });
});

const SHARED_DOCUMENTS = 35;

describe("the shared documents at the edges of the subset of YAML", () => {
  it("answers each document as Java does", () => {
    const text = documentsText();
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, SHARED_DOCUMENTS);
    assert.deepEqual(differencesOf(text), []);
  });
});

const SHARED_SCHEMAS = 78;

describe("the operations on dates", () => {
  it("answer each case as the calendar does", () => {
    const text = datesText();
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, SHARED_DATES);
    assert.deepEqual(differencesOf(text), []);
  });
});

describe("the shared schemas of OpenAPI that rules read", () => {
  it("answers each schema as Java does", () => {
    const text = schemasText();
    assert.equal(text.split("\n").filter((line) => line.length > 0).length, SHARED_SCHEMAS);
    assert.deepEqual(differencesOf(text), []);
  });
});

import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { keptOf } from "../src/kept.ts";
import { sealedOf } from "../src/sealed.ts";

describe("sealedOf", () => {
  it("opens what it sealed until its life ends, and nothing changed", () => {
    let now = 1_000;
    const sealed = sealedOf(100, () => now);
    const text = sealed.seal("state\nnonce");
    assert.equal(sealed.open(text), "state\nnonce");
    assert.equal(sealed.open(`${text}x`), undefined);
    // A first sign that differs from the sealed one, so the change never leaves the text as it was.
    const otherFirst = text.startsWith("a") ? "b" : "a";
    assert.equal(sealed.open(`${otherFirst}${text.slice(1)}`), undefined);
    assert.equal(sealedOf(100, () => now).open(text), undefined, "another key opens nothing");
    now += 101;
    assert.equal(sealed.open(text), undefined);
    assert.equal(sealed.open(undefined), undefined);
  });
});

describe("keptOf", () => {
  it("keeps a value under a secret until its idle time or its life ends", () => {
    let now = 0;
    const kept = keptOf<string>({ lifeMilliseconds: 100, idleMilliseconds: 30, limit: 2 }, () => now);
    const secret = kept.keep("Sam");
    now = 20;
    assert.equal(kept.find(secret), "Sam");
    now = 45;
    assert.equal(kept.find(secret), "Sam", "the last find counts as use");
    now = 80;
    assert.equal(kept.find(secret), undefined);
  });

  it("refuses a name it holds, and lets the oldest go at its limit", () => {
    const kept = keptOf<boolean>({ lifeMilliseconds: 100, idleMilliseconds: 100, limit: 2 }, () => 0);
    assert.equal(kept.keepAs("one", true), true);
    assert.equal(kept.keepAs("one", true), false);
    kept.keepAs("two", true);
    kept.keepAs("three", true);
    assert.equal(kept.find("one"), undefined);
    assert.equal(kept.take("two"), true);
    assert.equal(kept.find("two"), undefined);
  });
});

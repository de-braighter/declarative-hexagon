// A long text and a value with shared parts are read in a time that grows with their size.
// Each case here took minutes, or ended the memory, before its repair in this module or in Java.
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { build, check, Expressions } from "../src/index.ts";

const SIGNS = 200_000;
/** Generous for a slow runner: a linear read needs a fraction of it. */
const MOST_MILLISECONDS = 5_000;
/** Two parts a level, so a walk that follows each path meets two to this power of parts. */
const SHARED_LEVELS = 60;
const VALUE = "{name}";

const noImage = (path: string): never => {
  throw new Error(`the image ${path} is not given`);
};
const sourceOf = (definition: unknown) => ({ definition, image: noImage });
const definitionOf = (text: string) => ({
  title: text,
  body: [text, { fields: [`${VALUE} ${text}`] }],
  header: `*${text}*`,
});
const modelOf = (definition: unknown, data: Record<string, unknown>) =>
  build(sourceOf(definition), data, undefined, { expressions: Expressions.core });

function assertReadInTime(read: () => void): void {
  const start = performance.now();
  read();
  const taken = Math.round(performance.now() - start);
  assert.ok(taken < MOST_MILLISECONDS, `read in ${taken} ms`);
}

function checkAndBuild(text: string): void {
  check(sourceOf(definitionOf(text)), { name: "text" });
  modelOf(definitionOf(text), { name: "N" });
}

describe("the time of a read", () => {
  it("grows with the length of a text of opening brackets", () => {
    const brackets = "{".repeat(SIGNS);
    assertReadInTime(() => checkAndBuild(brackets));
    assert.equal(modelOf(definitionOf(brackets), { name: "N" }).title, brackets);
  });

  it("grows with the length of a text of spaces before another sign", () => {
    assertReadInTime(() => checkAndBuild(`a${" ".repeat(SIGNS)}b`));
  });

  it("grows with the length of a text of values", () => {
    assertReadInTime(() => checkAndBuild(VALUE.repeat(SIGNS / VALUE.length)));
  });

  it("does not grow with the paths to a part that the data holds many times", () => {
    let part: Record<string, unknown> = { name: "N" };
    for (let level = 0; level < SHARED_LEVELS; level += 1) {
      part = { name: "N", left: part, right: part };
    }
    assertReadInTime(() => assert.equal(modelOf({ title: VALUE, body: [] }, part).title, "N"));
  });
});

describe("data that holds itself", () => {
  it("is built, since only a path reads it", () => {
    const order: Record<string, unknown> = { name: "N" };
    order.lines = [
      { order, text: "one" },
      { order, text: "two" },
    ];
    order.self = order;
    const definition = { title: VALUE, body: [{ table: "lines", columns: ["text"] }] };
    assertReadInTime(() => assert.equal(modelOf(definition, order).title, "N"));
  });
});

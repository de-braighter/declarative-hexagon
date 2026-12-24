import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { build, check, Expressions, jsonOf, judge, readShape } from "../src/index.ts";
import { casesText, checkCasesText, stored } from "./cases.ts";

const noImage = (path: string): never => {
  throw new Error(`no image ${path}`);
};
const source = (definition: object) => ({
  definition: { title: "T", ...definition },
  image: noImage,
});
type Case = {
  name: string;
  core?: boolean;
  model?: unknown;
  error?: string | null;
  coreError?: string;
};
const cases = (file: string) => JSON.parse(stored(file)) as Case[];

describe("the shared cases", () => {
  it("are what this implementation answers", () => {
    assert.equal(stored("cases.json"), casesText(), "run `npm run cases` and review the diff");
    assert.equal(stored("check-cases.json"), checkCasesText(), "run `npm run cases` and review the diff");
  });

  it("hold a model, a refusal and a refusal of the core, so every kind of answer is compared", () => {
    const all = cases("cases.json"),
      core = all.filter((one) => one.core);
    assert.equal(all.length, 104);
    assert.equal(core.length, 84);
    assert.ok(
      core.some((one) => one.model !== undefined) &&
        core.some((one) => one.error !== undefined) &&
        all.some((one) => one.coreError !== undefined),
    );
    const checks = cases("check-cases.json");
    assert.equal(checks.length, 83);
    assert.ok(checks.some((one) => one.error === null) && checks.some((one) => one.error !== null));
  });
});

describe("a definition judged without data", () => {
  const shape = { number: "text", total: "number?", lines: [{ text: "text", amount: "number" }] };

  it("takes a definition whose paths lie in the shape, and builds nothing that it keeps", () => {
    const definition = source({
      body: [
        "{number}",
        {
          table: "lines",
          columns: { Text: "text", Amount: "amount | money" },
          totals: { Amount: "total | money" },
        },
      ],
    });
    check(definition, shape);
    judge(definition, undefined, { expressions: Expressions.core, shape: readShape(shape) });
  });

  it("names the place of a path that the shape does not hold", () => {
    assert.throws(() => check(source({ body: ["x", "{numbr}"] }), shape), {
      message: 'body[2]: "numbr" is not in the shape of the data',
    });
  });

  it("finds by a trial what only a build shows, and says which data it tried", () => {
    assert.throws(() => check(source({ body: [{ fields: { N: "number | money" } }] }), shape), {
      message: 'body[1]: format "money" needs a number, not "Text"',
    });
    assert.throws(() => check(source({ body: [{ if: "total > 100", text: "Much" }] }), shape), {
      message:
        'body[1]: "total > 100": "total" may hold no value; show the block only if it holds one, with if: total',
    });
    assert.throws(
      () => check(source({ body: [{ if: "number == 'never'", fields: { N: "number | date" } }] }), shape),
      { message: 'with every block shown: body[1]: "Text" is not a date' },
    );
  });

  it("builds nothing on trial where the shape is open, and still reads the paths that it knows", () => {
    check(source({ body: ["{anything.below}"] }), { anything: "any" });
    assert.throws(() => check(source({ body: ["{nam}"] }), { name: "text", anything: "any" }), {
      message: 'body[1]: "nam" is not in the shape of the data',
    });
  });

  it("refuses a shape that is none, with its place", () => {
    assert.throws(
      () => readShape({ lines: [{ amount: "money" }] }),
      /^Error: shape\.lines\[\]\.amount: expected text, number, boolean, day/,
    );
  });
});

describe("the model", () => {
  it("leaves the module as plain JSON", () => {
    const model = jsonOf(build(source({ body: [{ fields: { Day: "day | date" } }] }), { day: "2026-12-23" }));
    assert.deepEqual(JSON.parse(JSON.stringify(model)), model);
  });

  it("is built without any global of Node.js, so a page can build it", async () => {
    const { readdirSync, readFileSync } = await import("node:fs");
    const directory = new URL("../src/", import.meta.url);
    for (const file of readdirSync(directory)) {
      assert.doesNotMatch(
        readFileSync(new URL(file, directory), "utf8"),
        /\bBuffer\b|\bprocess\b|from "node:|require\(/,
        file,
      );
    }
  });
});

describe("data that leaves out what it may", () => {
  const shape = readShape({ total: "number?", lines: [{ amount: "number", note: "text?" }] });
  const definition = source({ body: ["{total | money}", { table: "lines", columns: ["amount", "note"] }] });
  const data = { lines: [{ amount: 1 }] };

  it("reads as no value where the build knows the shape", () => {
    const model = jsonOf(build(definition, data, undefined, { expressions: Expressions.core, shape }));
    assert.deepEqual(JSON.parse(JSON.stringify(model)).blocks[0].runs, [{ text: "" }]);
  });

  it("is refused without a shape, since a path that the data lacks may be a typing mistake", () => {
    assert.throws(() => build(definition, data), /^Error: body\[1\]: "total" is not in the data$/);
  });
});

describe("a definition that computes, judged against a shape", () => {
  const shape = readShape({ total: "number?", lines: [{ amount: "number" }] });
  const judged = (text: string) => judge(source({ body: [text] }), undefined, { shape });

  it("reads the expression of a sum in a row of its list", () => {
    judged("{sum(lines, amount)} of {count(lines)}");
    assert.throws(() => judged("{sum(lines, amont)}"), /"amont" is not in the shape of the data/);
  });

  it("refuses a value that may be none where a number is needed", () => {
    assert.throws(() => judged("{total * 2}"), /"total \* 2": "total" may hold no value/);
    assert.throws(() => judged("{round(total, 1)}"), /"total" may hold no value/);
    judge(source({ body: [{ if: "total", text: "{total * 2}" }] }), undefined, { shape });
  });
});

/** A text of opening brackets alone was read once per bracket, so a long one stalled a commit. */
const MANY_BRACKETS = "{".repeat(200_000);
/** Generous for a slow runner: the old search took minutes for this text. */
const MOST_MILLISECONDS = 5_000;

describe("a text of many opening brackets", () => {
  it("is read in a time that grows with its length, in a text, a title, a field and a band", () => {
    const definition = {
      title: MANY_BRACKETS,
      body: [MANY_BRACKETS, { fields: [`{name} ${MANY_BRACKETS}`] }],
      header: `*${MANY_BRACKETS}*`,
    };
    const source = { definition, image: noImage };
    const start = performance.now();
    check(source, { name: "text" });
    const model = build(source, { name: "N" }, undefined, { expressions: Expressions.core });
    assert.ok(performance.now() - start < MOST_MILLISECONDS);
    assert.equal(model.title, MANY_BRACKETS);
  });
});

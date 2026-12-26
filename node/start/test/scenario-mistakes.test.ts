import assert from "node:assert/strict";
import { writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { describe, it } from "node:test";
import { playedScenariosOf } from "../src/index.ts";
import { EXAMPLES, failureOf, scenarioFileWith } from "./scenario-files.ts";

const EXPENSES = join(EXAMPLES, "expenses/weave.yaml");
const TRAIN = "{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }";

describe("a mistake in the scenarios", () => {
  it("is found before the first step, with every other wrong name", async () => {
    const playing = failureOf(
      EXPENSES,
      "{ as: Max, do: create, at: /expenses, with: { titel: Train }, name: train }",
      "{ as: Sam, do: refund, item: train }",
      "{ as: Sam, do: read, item: hotel }",
      "{ as: Sam, do: read, item: train, then: { state: open } }",
      "{ as: Sam, do: list, at: /costs }",
      "{ as: Sam, do: list, item: train }",
      "{ as: Sam, do: create, at: /expenses, name: train }",
      "{ as: Sam, do: delete, item: train, then: { title: Train } }",
    );
    const message = await playing.then(
      () => "",
      (error: Error) => error.message,
    );
    assert.deepEqual(message.split("\n").slice(1), [
      "- one: step 1: there is no person Max",
      "- one: step 1: create takes no titel",
      "- one: step 2: the contract offers no refund at /expenses",
      "- one: step 3: no step before names an item hotel",
      "- one: step 4: an item has no state",
      "- one: step 5: the contract has no resource /costs",
      "- one: step 6: list needs the path of a resource in 'at'",
      "- one: step 7: there is an item train already",
      "- one: step 8: a deletion answers nothing",
    ]);
  });
});

describe("names and applications that no scenario can speak of", () => {
  it("are found inside a list within a list", async () => {
    const step = "{ as: Sam, do: create, at: /expenses, with: { title: [ [ { item: hotel } ] ] } }";
    await assert.rejects(failureOf(EXPENSES, step), /no step before names an item hotel/);
  });

  it("are applications made of others", async () => {
    const weave = join(dirname(scenarioFileWith()), "weave.yaml");
    writeFileSync(weave, `parts: { todo: { use: ${join(EXAMPLES, "tasks/weave.yaml")} } }\n`);
    await assert.rejects(failureOf(weave, "{ do: list, at: /tasks }"), /made of others has no scenarios yet/);
  });
});

describe("a scenario that proves nothing", () => {
  it("is a refusal of what nobody can do", async () => {
    const refused = "{ as: Sam, do: approve, item: train, refused: 403 }";
    await assert.rejects(failureOf(EXPENSES, TRAIN, refused), /no scenario has a person who may do this/);
  });

  it("is a wrong form", async () => {
    const scenarios = scenarioFileWith(
      "{ as: Sam, do: list, at: /expenses, refused: 200 }",
      "{ as: Sam, at: /expenses }",
    );
    await assert.rejects(playedScenariosOf({ scenarios, weave: EXPENSES }), (error: Error) => {
      assert.match(error.message, /minimum value of 400/);
      assert.match(error.message, /required property 'do'/);
      return true;
    });
  });
});

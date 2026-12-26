import assert from "node:assert/strict";
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { describe, it } from "node:test";
import { playedScenariosOf } from "../src/index.ts";
import { changedTasksOf, EXAMPLES, failureOf, replacedIn, scenarioFileWith } from "./scenario-files.ts";

const TASKS = join(EXAMPLES, "tasks/weave.yaml");
const EXPENSES = join(EXAMPLES, "expenses/weave.yaml");
const TRAIN = "{ as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }";

const LIST_OF_TASKS = 'get: { responses: { "200": { $ref: "#/components/responses/Tasks" }';
const listOfTasksWith = (parameters: string): readonly [string, string] => [
  LIST_OF_TASKS,
  LIST_OF_TASKS.replace("get: { ", () => `get: { parameters: [ ${parameters} ], `),
];

const FINISH =
  '  /tasks/{id}/finish:\n    parameters: [ { $ref: "#/components/parameters/id" } ]\n    post:\n';
const NOTE_INPUT =
  "      requestBody: { required: true, content: { application/json: { schema: { type: object, properties: { note: { type: string } } } } } }\n";
const TITLE = "title: { type: string, minLength: 1, maxLength: 200 }";
const NOTE = "        note: { type: string, readOnly: true }";

/** As ScenariosTest of the Java build, whose words these are. */
describe("the scenarios of an application", () => {
  for (const example of ["expenses", "tasks", "orders"]) {
    it(`hold for the example ${example}`, async () => {
      const folder = join(EXAMPLES, example);
      const results = await playedScenariosOf({
        scenarios: join(folder, "scenarios.yaml"),
        weave: join(folder, "weave.yaml"),
      });
      assert.deepEqual(
        results.filter((result) => result.failure !== undefined),
        [],
      );
      assert.ok(results.length > 2);
    });
  }

  it("hold for the library with its handwritten code", async () => {
    const folder = join(EXAMPLES, "library");
    const results = await playedScenariosOf({
      scenarios: join(folder, "scenarios.yaml"),
      weave: join(folder, "weave.yaml"),
      code: [join(folder, "code.ts")],
    });
    assert.deepEqual(
      results.filter((result) => result.failure !== undefined),
      [],
    );
  });
});

describe("what a scenario notices", () => {
  it("is who acts on what is out of date until they look again", async () => {
    const failure = await failureOf(
      TASKS,
      "{ as: Sam, do: create, at: /tasks, with: { title: First }, name: task }",
      "{ as: Lea, do: read, item: task }",
      "{ as: Sam, do: update, item: task, with: { title: Second } }",
      "{ as: Lea, do: finish, item: task, refused: 412 }",
      "{ as: Lea, do: read, item: task, then: { title: Second } }",
      "{ as: Lea, do: finish, item: task }",
      "{ as: Sam, do: delete, item: task, refused: 412 }",
    );
    assert.equal(failure, undefined);
  });

  for (const [step, words] of [
    ["{ as: Sam, do: list, at: /expenses, then: [] }", "must list [], and lists [train]"],
    [
      "{ as: Sam, do: read, item: train, then: { title: Bus, amount: 12.5 } }",
      'title must be "Bus", and is "Train"',
    ],
    [
      "{ as: Sam, do: read, item: train, then: { amount: 12.50, status: null } }",
      'status must be null, and is "open"',
    ],
    ["{ as: Sam, do: read, item: train, then: { amount: 12 } }", "amount must be 12, and is 12.5"],
    ["{ as: Lea, do: approve, item: train, refused: 409 }", "must be refused with 409, and was done"],
    ["{ as: Kim, do: pay, item: train }", "refused with 409"],
    ["{ as: Kim, do: pay, item: train, refused: 422 }", "must be refused with 422, and was with 409"],
    [
      "{ as: Sam, do: update, item: train, with: { amount: 0 }, refused: { status: 400, property: title } }",
      "the refusal must be about title",
    ],
  ] as const) {
    it(`is what is broken: ${words}`, async () => {
      const failure = await failureOf(EXPENSES, TRAIN, step);
      assert.ok(failure?.startsWith("step 2 (") && failure.includes(`: ${words}`), failure);
    });
  }
});

describe("the steps of a scenario", () => {
  it("give a sorted list an order", async () => {
    const weave = changedTasksOf(
      listOfTasksWith("{ name: sort, in: query, schema: { type: string, enum: [title, -title] } }"),
    );
    const failure = await failureOf(
      weave,
      "{ do: create, at: /tasks, with: { title: B }, name: b }",
      "{ do: create, at: /tasks, with: { title: A }, name: a }",
      "{ do: list, at: /tasks, with: { sort: title }, then: [a, b] }",
      "{ do: list, at: /tasks, then: [b, a] }",
      "{ do: list, at: /tasks, with: { sort: -title }, then: [a, b] }",
    );
    assert.equal(failure, "step 5 (somebody: list /tasks): must list [a, b], and lists [b, a]");
  });

  it("read a list to its end, also where it comes in pages", async () => {
    const limit = "{ name: limit, in: query, schema: { type: integer, minimum: 1, maximum: 9, default: 1 } }";
    const offset = "{ name: offset, in: query, schema: { type: integer, minimum: 0, default: 0 } }";
    const failure = await failureOf(
      changedTasksOf(listOfTasksWith(`${limit}, ${offset}`)),
      "{ do: create, at: /tasks, with: { title: A }, name: a }",
      "{ do: create, at: /tasks, with: { title: B }, name: b }",
      "{ do: list, at: /tasks, then: [a, b] }",
      "{ do: list, at: /tasks, with: { limit: 1, offset: 1 } }",
      "{ do: list, at: /tasks, then: [a] }",
    );
    assert.equal(failure, "step 5 (somebody: list /tasks): must list [a], and lists [a, b]");
  });

  it("let who has seen an item remember it when it is gone, and tell the others that it is gone", async () => {
    const gone = "{ as: Sam, do: delete, item: train }";
    const change = (person: string, status: number): string =>
      `{ as: ${person}, do: update, item: train, with: { amount: 13 }, refused: ${status} }`;
    assert.equal(await failureOf(EXPENSES, TRAIN, gone, change("Sam", 404)), undefined);
    assert.equal(await failureOf(EXPENSES, TRAIN, gone, change("Pia", 404)), undefined);
    assert.match((await failureOf(EXPENSES, TRAIN, gone, change("Pia", 400))) ?? "", /was with 404/);
  });
});

describe("a step with little to say", () => {
  it("sends the empty form of an action that asks for one", async () => {
    const weave = changedTasksOf(
      [FINISH, FINISH + NOTE_INPUT],
      ["to: done }", "to: done, set: { note: note } }"],
    );
    const contract = join(dirname(weave), "openapi.yaml");
    writeFileSync(contract, replacedIn(readFileSync(contract, "utf8"), TITLE, `${TITLE}\n${NOTE}`));
    const failure = await failureOf(
      weave,
      "{ do: create, at: /tasks, with: { title: A }, name: a }",
      "{ do: finish, item: a, then: { note: null } }",
      "{ do: create, at: /tasks, with: { title: B }, name: b }",
      "{ do: finish, item: b, with: { note: Well done }, then: { note: Well done } }",
    );
    assert.equal(failure, undefined);
  });
});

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

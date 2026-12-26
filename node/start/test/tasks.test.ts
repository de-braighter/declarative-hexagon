import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { checkWeave } from "../src/index.ts";
import { changedTasksOf, EXAMPLES, scenarioFileWith } from "./scenario-files.ts";

const MAIN = fileURLToPath(new URL("../src/main.ts", import.meta.url));
const TASKS = join(EXAMPLES, "tasks/weave.yaml");

const run = (...commandLine: readonly string[]) => {
  const { status, stdout, stderr } = spawnSync(process.execPath, [MAIN, ...commandLine], {
    encoding: "utf8",
  });
  return { status, stdout, stderr };
};

describe("the command that starts nothing", () => {
  it("says that the files hold no mistake", () => {
    assert.deepEqual(run("--weave", TASKS, "--check"), {
      status: 0,
      stdout: `${TASKS}: no mistakes found\n`,
      stderr: "",
    });
  });

  it("names a mistake and ends with 1", () => {
    const weave = changedTasksOf(["", ""], ["to: done", "to: gone"]);
    const { status, stdout, stderr } = run("--weave", weave, "--check");
    assert.deepEqual([status, stdout], [1, ""]);
    assert.match(stderr, /names the state 'gone'/);
  });

  it("plays scenarios, and ends with 1 where the application breaks one", () => {
    const created = "{ do: create, at: /tasks, with: { title: A }, name: a }";
    const kept = run("--weave", TASKS, "--scenarios", scenarioFileWith(created));
    assert.deepEqual(kept, { status: 0, stdout: "ok      one\n", stderr: "" });
    const broken = run(
      "--weave",
      TASKS,
      "--scenarios",
      scenarioFileWith(created, "{ do: list, at: /tasks, then: [] }"),
    );
    assert.deepEqual(broken, {
      status: 1,
      stdout: "FAILED  one: step 2 (somebody: list /tasks): must list [], and lists [a]\n",
      stderr: "",
    });
  });
});

describe("the command that compares two applications", () => {
  const APART = fileURLToPath(new URL("../../../conformance/messages/fixtures/apart", import.meta.url));
  const ORDERS = join(APART, "orders/weave.yaml");
  const PARCELS = join(APART, "parcels/weave.yaml");

  it("names the messages they agree on", () => {
    assert.deepEqual(run("--weave", ORDERS, "--fits", PARCELS), {
      status: 0,
      stdout: `${ORDERS} and ${PARCELS} agree on order.placed, parcel.packed\n`,
      stderr: "",
    });
  });

  it("ends with 1 where no message goes between them", () => {
    assert.deepEqual(run("--weave", ORDERS, "--fits", TASKS), {
      status: 1,
      stdout: `neither ${ORDERS} nor ${TASKS} receives a message that the other sends\n`,
      stderr: "",
    });
  });
});

describe("the command line of a task", () => {
  it("asks for one task, and takes no option of a start", () => {
    const both = run("--weave", TASKS, "--check", "--scenarios", "scenarios.yaml");
    assert.deepEqual([both.status, both.stdout], [2, ""]);
    assert.match(both.stderr, /one task at a time/);
    assert.equal(run("--weave", TASKS, "--check", "--port", "80").status, 2);
  });

  it("ends with 1 where the weave file is missing", () => {
    const { status, stdout, stderr } = run("--weave", "/nowhere.yaml", "--check");
    assert.deepEqual([status, stdout], [1, ""]);
    assert.match(stderr, /\/nowhere.yaml/);
  });

  it("writes a long report to its end", () => {
    const folder = dirname(scenarioFileWith("{ do: list, at: /tasks }"));
    const file = join(folder, "many.yaml");
    const names = Array.from({ length: 80 }, (_, position) => `${"a".repeat(1000)}${position}`);
    writeFileSync(
      file,
      `scenarios:\n${names.map((name) => `  ${name}: [ { do: list, at: /tasks } ]\n`).join("")}`,
    );
    const { stdout } = run("--weave", TASKS, "--scenarios", file);
    assert.equal(stdout, names.map((name) => `ok      ${name}\n`).join(""));
  });
});

describe("checkWeave", () => {
  it("asks for no sign-in, although the contract asks for a person", async () => {
    await checkWeave({ weave: join(EXAMPLES, "expenses/weave.yaml") });
  });

  it("names the handwritten code that is missing", async () => {
    await assert.rejects(
      checkWeave({ weave: join(EXAMPLES, "library/weave.yaml") }),
      /hook 'atMostFourWeeks' is not registered/,
    );
  });
});

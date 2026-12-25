import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import {
  canonicalTextOf,
  isRefusal,
  type Json,
  jsonOf,
  plansOf,
  ruleValueOf,
  schemaTypesOf,
} from "@de-braighter/hexagon-rules";
import { type ChunkWorker, chunkWorkerOf, interpretedFoldOf } from "../src/index.ts";
import {
  caseStateOf,
  type Row,
  rowAt,
  ScriptedCheckpoints,
  stateJsonOf,
  textAt,
  wholeNumberAt,
} from "./scripted.ts";
import { ScriptedSource } from "./scripted-source.ts";

const CASES = fileURLToPath(new URL("../../../conformance/chunks/", import.meta.url));
const EXAMPLE = fileURLToPath(new URL("../../../example/chunks/", import.meta.url));

const plans = plansOf(
  readFileSync(`${EXAMPLE}rules.yaml`, "utf8"),
  schemaTypesOf(new Map([["openapi", readFileSync(`${EXAMPLE}openapi.yaml`, "utf8")]])),
);
if (isRefusal(plans)) {
  throw new Error(`the rules of the example must compile: ${plans.message}`);
}

const rowsOf = (json: Json | undefined): readonly Row[] => {
  const isRows = Array.isArray(json) && json.every((row) => row instanceof Map);
  if (!isRows) {
    throw new TypeError("malformed case: expected a list of objects");
  }
  return json;
};

const messageOf = (refusal: unknown): string =>
  refusal instanceof Error ? refusal.message : String(refusal);

/** A worker of a case, with the source and the store that script it. */
interface CaseRun {
  readonly worker: ChunkWorker;
  readonly source: ScriptedSource;
  readonly checkpoints: ScriptedCheckpoints;
}

function startCase(testCase: Row): CaseRun {
  const checkpoints = new ScriptedCheckpoints(caseStateOf(rowAt(testCase, "start")));
  const source = new ScriptedSource(rowAt(testCase, "deliveries"), checkpoints);
  const plan = plans instanceof Map ? plans.get(textAt(testCase, "rule")) : undefined;
  if (plan === undefined) {
    throw new TypeError(`malformed case: no rule ${textAt(testCase, "rule")}`);
  }
  const context = ruleValueOf(rowAt(testCase, "context"));
  return {
    worker: chunkWorkerOf({
      source,
      checkpoints,
      fold: interpretedFoldOf(plan),
      input: textAt(testCase, "input"),
      context: context instanceof Map ? context : new Map(),
      limit: Number(wholeNumberAt(testCase, "limit")),
    }),
    source,
    checkpoints,
  };
}

/** What the worker answers to one step of a case, as JSON text. */
async function stepAnswerOf(run: CaseRun, step: Row): Promise<string> {
  run.source.prepare(step);
  run.checkpoints.prepare(step);
  let answer: string;
  try {
    answer =
      step.get("run") === true
        ? `"result":${canonicalTextOf(await run.worker.run())}`
        : `"state":${stateJsonOf(await run.worker.step())}`;
  } catch (refusal) {
    answer = `"refused":${JSON.stringify({ message: messageOf(refusal) })}`;
  }
  const calls = JSON.stringify(run.source.calls.splice(0));
  return `{${answer},"stored":${stateJsonOf(run.checkpoints.stored)},"calls":${calls}}`;
}

async function answerOf(testCase: Row): Promise<string> {
  const name = JSON.stringify(textAt(testCase, "name"));
  let run: CaseRun;
  try {
    run = startCase(testCase);
  } catch (refusal) {
    if (refusal instanceof TypeError && refusal.message.startsWith("malformed case")) {
      throw refusal;
    }
    return `{"name":${name},"start":${JSON.stringify({ message: messageOf(refusal) })}}`;
  }
  const steps: string[] = [];
  for (const step of rowsOf(testCase.get("steps"))) {
    steps.push(await stepAnswerOf(run, step));
  }
  return `{"name":${name},"start":{"started":true},"steps":[${steps.join(",")}]}`;
}

describe("the shared cases of the chunk worker", () => {
  const file = jsonOf(readFileSync(`${CASES}cases.json`, "utf8"));
  const cases = rowsOf(file instanceof Map ? file.get("cases") : undefined);
  const answers = jsonOf(readFileSync(`${CASES}answers.json`, "utf8"));
  const expected = Array.isArray(answers) ? answers : [];
  it("hold an answer for every case", () => {
    assert.equal(expected.length, cases.length);
  });
  for (const [position, testCase] of cases.entries()) {
    it(textAt(testCase, "name"), async () => {
      // Both sides are read by the JSON of the rules, so a revision compares by all its digits.
      assert.deepEqual(jsonOf(await answerOf(testCase)), expected[position]);
    });
  }
});

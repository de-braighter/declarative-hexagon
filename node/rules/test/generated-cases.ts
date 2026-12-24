import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { performance } from "node:perf_hooks";
import {
  type Answer,
  AnswerKind,
  answerOf,
  canonicalOf,
  factsOf,
  isRefusal,
  plansOf,
  ruleValueOf,
} from "../src/index.ts";
import { RULES } from "./shared-cases.ts";

/** The time one generated case may take at most (LAWS.md, section 3.3). */
export const MILLISECONDS_PER_CASE = 2000;

const FROZEN_HASH = /sha256 of `generated\.jsonl` is `([0-9a-f]{64})`/;

/** One generated case, as conformance/rules/generator writes it. */
interface GeneratedLine {
  readonly id: string;
  readonly law: string;
  readonly label: string;
  readonly document: string;
  readonly rule: string;
  readonly facts: unknown;
  readonly expected?: unknown;
  readonly invalid?: string;
}

/** A case whose answer differs from the oracle's, or that took too long. */
export interface Difference {
  readonly id: string;
  readonly law: string;
  readonly label: string;
  readonly expected: string;
  readonly answered: string;
}

/** The sha256 that the first amendment of LAWS.md freezes, or null before the freeze. */
export function frozenHashOf(): string | null {
  return FROZEN_HASH.exec(readFileSync(`${RULES}LAWS.md`, "utf8"))?.[1] ?? null;
}

export const generatedText = (): string => readFileSync(`${RULES}generated.jsonl`, "utf8");

export const hashOf = (text: string): string => createHash("sha256").update(text, "utf8").digest("hex");

const outcomeOf = (answer: Answer): string =>
  answer.kind === AnswerKind.value ? JSON.stringify(canonicalOf(answer.value)) : `invalid at ${answer.stage}`;

function answeredOf(line: GeneratedLine): string {
  const plans = plansOf(line.document);
  if (isRefusal(plans)) {
    return outcomeOf(plans);
  }
  const plan = plans.get(line.rule);
  return plan === undefined ? `no rule ${line.rule}` : outcomeOf(answerOf(plan, line.facts));
}

/** The answer, or the crash of the build as a difference, so one case never stops the run (section 5). */
function guardedAnswerOf(line: GeneratedLine): string {
  try {
    return answeredOf(line);
  } catch (failure) {
    return `crash: ${String(failure)}`;
  }
}

const expectedOf = (line: GeneratedLine): string =>
  line.invalid === undefined
    ? JSON.stringify(canonicalOf(ruleValueOf(line.expected)))
    : `invalid at ${line.invalid}`;

function differenceOf(text: string): Difference | null {
  // The lines are data of this repository in the form that LAWS.md, section 4, states.
  const line = factsOf(text) as GeneratedLine;
  const started = performance.now();
  const answered = guardedAnswerOf(line);
  const late = performance.now() - started > MILLISECONDS_PER_CASE;
  const expected = expectedOf(line);
  if (answered === expected && !late) {
    return null;
  }
  return {
    id: line.id,
    law: line.law,
    label: line.label,
    expected,
    answered: late ? `${answered}, late` : answered,
  };
}

/** Every difference of the generated cases; a difference does not stop the run (LAWS.md, section 5). */
export const differencesOf = (text: string): readonly Difference[] =>
  text
    .split("\n")
    .filter((line) => line.length > 0)
    .map(differenceOf)
    .filter((difference): difference is Difference => difference !== null);

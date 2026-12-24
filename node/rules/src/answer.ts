import { compile } from "./compile.ts";
import { noSchemas, type SchemaTypes } from "./contract.ts";
import { InvalidRule } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { Rational } from "./rational.ts";
import { run } from "./run.ts";
import { isList, isRecord, recordOf, ruleValueOf, type Value } from "./value.ts";

/** Where a rule fails: when its document is read, or when it runs on its facts. */
export const Stage = { compile: "compile", evaluate: "evaluate" } as const;
export type Stage = (typeof Stage)[keyof typeof Stage];

/** The two kinds of answer. */
export const AnswerKind = { value: "value", invalid: "invalid" } as const;
export type AnswerKind = (typeof AnswerKind)[keyof typeof AnswerKind];

/** What a rule gives for its facts: a value, or a refusal at a stage with Java's kind of message. */
export type Answer =
  | { readonly kind: typeof AnswerKind.value; readonly value: Value }
  | { readonly kind: typeof AnswerKind.invalid; readonly stage: Stage; readonly message: string };

export type Refusal = Extract<Answer, { readonly kind: typeof AnswerKind.invalid }>;

/** Whether a compilation was refused. */
export const isRefusal = (outcome: ReadonlyMap<string, Plan> | Refusal): outcome is Refusal =>
  !(outcome instanceof Map);

function refusalOf(stage: Stage, failure: unknown): Refusal {
  if (failure instanceof InvalidRule) {
    return { kind: AnswerKind.invalid, stage, message: failure.message };
  }
  throw failure;
}

/** Compiles a document, or answers why it is refused. */
export function plansOf(
  document: string,
  schemas: SchemaTypes = noSchemas,
): ReadonlyMap<string, Plan> | Refusal {
  try {
    return compile(document, schemas);
  } catch (failure) {
    return refusalOf(Stage.compile, failure);
  }
}

/** Runs a compiled rule on facts as `jsonOf` reads them, and answers its value or why it is refused. */
export function answerOf(plan: Plan, facts: unknown): Answer {
  try {
    return { kind: AnswerKind.value, value: run(plan, recordOf(ruleValueOf(facts))) };
  } catch (failure) {
    return refusalOf(Stage.evaluate, failure);
  }
}

/** The value as the canonical JSON text of the shared cases, with the fields of a record in their order. */
export function canonicalTextOf(value: Value): string {
  if (value instanceof Rational) {
    return `{"$number":${JSON.stringify(value.toString())}}`;
  }
  if (isList(value)) {
    return `[${value.map(canonicalTextOf).join(",")}]`;
  }
  if (isRecord(value)) {
    // Written from the Map itself: an object of JavaScript would put a field such as "1" first (L16).
    return `{${[...value].map(([name, item]) => `${JSON.stringify(name)}:${canonicalTextOf(item)}`).join(",")}}`;
  }
  return JSON.stringify(value);
}

import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { performance } from "node:perf_hooks";
import {
  type Answer,
  AnswerKind,
  answerOf,
  canonicalTextOf,
  isRefusal,
  type Json,
  NumberText,
  plansOf,
  type SchemaTypes,
  schemaTypesOf,
} from "../src/index.ts";
import { expectedTextOf, RULES, rowOf, textAt } from "./shared-cases.ts";

/** The time one generated case may take at most (LAWS.md, section 3.3). */
export const MILLISECONDS_PER_CASE = 2000;

const FROZEN_HASH = /sha256 of `generated\.jsonl` is `([0-9a-f]{64})`/;
const FROZEN_BOUNDS_HASH = /sha256 of `bounds\.jsonl` is `([0-9a-f]{64})`/;

/** One generated case, as conformance/rules/generator writes it. */
interface GeneratedLine {
  readonly id: string;
  readonly law: string;
  readonly label: string;
  readonly document: string;
  readonly rule: string;
  readonly facts: Json | undefined;
  readonly schemas: SchemaTypes;
  readonly expected: string;
}

const PAD = "@pad@";

/** The document of a line, with its padding written out where the line asks for one, as for a size limit. */
function documentOf(row: ReadonlyMap<string, Json>): string {
  const document = textAt(row, "document") ?? "";
  const pad = row.get("pad");
  if (!(pad instanceof Map)) {
    return document;
  }
  const times = pad.get("times");
  return document.replace(
    PAD,
    String(pad.get("text")).repeat(times instanceof NumberText ? Number(times.text) : 0),
  );
}

/** The OpenAPI documents of a line by name, which its schema references read. */
function schemasOf(row: ReadonlyMap<string, Json>): SchemaTypes {
  const schemas = row.get("schemas");
  const sourcesByName = new Map<string, string>();
  if (schemas instanceof Map) {
    for (const [name, source] of schemas) {
      sourcesByName.set(name, String(source));
    }
  }
  return schemaTypesOf(sourcesByName);
}

function generatedLineOf(text: string): GeneratedLine {
  const row = rowOf(text);
  const invalid = textAt(row, "invalid");
  return {
    id: textAt(row, "id") ?? "",
    law: textAt(row, "law") ?? "",
    label: textAt(row, "label") ?? "",
    document: documentOf(row),
    rule: textAt(row, "rule") ?? "",
    facts: row.get("facts"),
    schemas: schemasOf(row),
    expected: invalid === null ? (expectedTextOf(row) ?? "no answer") : `invalid at ${invalid}`,
  };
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

/** The sha256 that the first amendment of BOUNDS.md freezes, or null before the freeze. */
export function frozenBoundsHashOf(): string | null {
  return FROZEN_BOUNDS_HASH.exec(readFileSync(`${RULES}BOUNDS.md`, "utf8"))?.[1] ?? null;
}

export const boundsText = (): string => readFileSync(`${RULES}bounds.jsonl`, "utf8");

/** The hand-written documents at the edges of the subset of YAML, in the form of the generated cases. */
export const documentsText = (): string => readFileSync(`${RULES}documents.jsonl`, "utf8");

/** The hand-written cases of the operations on dates, in the form of the generated cases. */
export const datesText = (): string => readFileSync(`${RULES}dates.jsonl`, "utf8");

/** The hand-written cases of the schemas of OpenAPI that a rule reads, each line with its documents by name. */
export const schemasText = (): string => readFileSync(`${RULES}schemas.jsonl`, "utf8");

export const hashOf = (text: string): string => createHash("sha256").update(text, "utf8").digest("hex");

const outcomeOf = (answer: Answer): string =>
  answer.kind === AnswerKind.value ? canonicalTextOf(answer.value) : `invalid at ${answer.stage}`;

function answeredOf(line: GeneratedLine): string {
  const plans = plansOf(line.document, line.schemas);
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

function differenceOf(text: string): Difference | null {
  const line = generatedLineOf(text);
  const started = performance.now();
  const answered = guardedAnswerOf(line);
  const late = performance.now() - started > MILLISECONDS_PER_CASE;
  const { expected } = line;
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

import { readFileSync } from "node:fs";
import {
  type Composition,
  canonicalTextOf,
  compositionsOf,
  InvalidRule,
  isRefusal,
  type Json,
  plansOf,
  ruleValueOf,
  runComposition,
  schemaTypesOf,
} from "../src/index.ts";
import {
  EXAMPLES,
  exampleSchemas,
  expectedTextOf,
  librariesOf,
  linesOf,
  rowOf,
  textAt,
} from "./shared-cases.ts";

/** A line whose answer differs from the one it expects. */
export interface CompositionDifference {
  readonly id: string;
  readonly label: string;
  readonly expected: string;
  readonly answered: string;
}

type Row = ReadonlyMap<string, Json>;
const COMPILE_REFUSED = "invalid at compile";

function answeredOf(composition: Composition, facts: Json | undefined): string {
  try {
    const value = ruleValueOf(facts);
    if (!(value instanceof Map)) {
      throw new InvalidRule("expected an object of facts");
    }
    return canonicalTextOf(runComposition(composition, value));
  } catch (failure) {
    return failure instanceof InvalidRule ? "invalid at evaluate" : `crash: ${String(failure)}`;
  }
}

/** The composition that a line runs from its own documents, or the refusal of compile. */
function ownCompositionOf(row: Row): Composition | string {
  const schemas = row.get("schemas");
  const sources = new Map(
    schemas instanceof Map ? [...schemas].map(([name, text]) => [name, String(text)]) : [],
  );
  const plans = plansOf(textAt(row, "rules") ?? "", schemaTypesOf(sources));
  if (isRefusal(plans)) {
    return COMPILE_REFUSED;
  }
  try {
    return (
      compositionsOf(textAt(row, "compositions") ?? "", plans).get(textAt(row, "composition") ?? "") ?? "none"
    );
  } catch (failure) {
    return failure instanceof InvalidRule ? COMPILE_REFUSED : `crash: ${String(failure)}`;
  }
}

const expectedOf = (row: Row): string => expectedTextOf(row) ?? `invalid at ${textAt(row, "invalid")}`;

/** The longest time one line may take, as LAWS.md 3.3 bounds a decision; a slower line is a difference. */
const MAX_MILLISECONDS_PER_LINE = 2_000;

function timedAnswerOf(composition: Composition, facts: Json | undefined): string {
  const start = performance.now();
  const answered = answeredOf(composition, facts);
  const elapsed = performance.now() - start;
  return elapsed > MAX_MILLISECONDS_PER_LINE ? `too slow: ${Math.round(elapsed)} ms` : answered;
}

function differenceOf(row: Row, composition: Composition | string): CompositionDifference | null {
  const answered =
    typeof composition === "string" ? composition : timedAnswerOf(composition, row.get("facts"));
  const expected = expectedOf(row);
  if (answered === expected) {
    return null;
  }
  return { id: textAt(row, "id") ?? "", label: textAt(row, "label") ?? "", expected, answered };
}

const isDifference = (difference: CompositionDifference | null): difference is CompositionDifference =>
  difference !== null;

/** Every line of compositions.jsonl that answers otherwise than the oracle. */
export const generatedDifferencesOf = (lines: readonly string[]): readonly CompositionDifference[] =>
  lines
    .map(rowOf)
    .map((row) => differenceOf(row, ownCompositionOf(row)))
    .filter(isDifference);

function renewalCompositionsOf(): ReadonlyMap<string, ReadonlyMap<string, Composition>> {
  const document = readFileSync(`${EXAMPLES}renewal/compositions.yaml`, "utf8");
  const byLibrary = new Map<string, ReadonlyMap<string, Composition>>();
  for (const [name, text] of librariesOf()) {
    if (name.startsWith("renewal")) {
      const plans = plansOf(text, exampleSchemas());
      if (isRefusal(plans)) {
        throw new Error(`the library ${name} must compile: ${plans.message}`);
      }
      byLibrary.set(name, compositionsOf(document, plans));
    }
  }
  return byLibrary;
}

/** Every line of composition-renewal.jsonl that Node answers otherwise than Java wrote. */
export function renewalDifferencesOf(lines: readonly string[]): readonly CompositionDifference[] {
  const byLibrary = renewalCompositionsOf();
  const compositionOf = (row: Row): Composition | string =>
    byLibrary.get(textAt(row, "library") ?? "")?.get(textAt(row, "composition") ?? "") ?? "none";
  return lines
    .map(rowOf)
    .map((row) => differenceOf(row, compositionOf(row)))
    .filter(isDifference);
}

export { linesOf };

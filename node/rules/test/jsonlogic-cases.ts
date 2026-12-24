import {
  canonicalTextOf,
  InvalidRule,
  type Json,
  type JsonLogicProvider,
  jsonLogicProviderOf,
  Kind,
  Rational,
  ruleValueOf,
  runJsonLogic,
  scalarType,
  type Type,
  type Value,
} from "../src/index.ts";
import { expectedTextOf, rowOf, textAt } from "./shared-cases.ts";

type Row = ReadonlyMap<string, Json>;

/** A line whose answer differs from the one Java wrote, or one that took longer than the measure allows. */
export interface JsonLogicDifference {
  readonly id: string;
  readonly label: string;
  readonly expected: string;
  readonly answered: string;
}

const COMPILE_REFUSED = "invalid at compile";
const EVALUATE_REFUSED = "invalid at evaluate";
/** The longest time one line may take, as JSONLOGIC.md §5 measures it; a slower line is a difference. */
const MAX_MILLISECONDS_PER_LINE = 2_000;
const NULLABLE_MARK = "?";
const NUMBER_MEMBER = "$number";
const REPEATED_RUNS = 2;

export function typeOf(text: string): Type {
  const nullable = text.endsWith(NULLABLE_MARK);
  const kind = Object.values(Kind).find((each) => each === text.replace(NULLABLE_MARK, ""));
  if (kind === undefined) {
    throw new Error(`a line names the unknown type ${text}`);
  }
  return { ...scalarType(kind), nullable };
}

function inputsOf(row: Row): ReadonlyMap<string, Type> {
  const inputs = row.get("inputs");
  return new Map(
    inputs instanceof Map ? [...inputs].map(([name, text]) => [name, typeOf(String(text))]) : [],
  );
}

/** A fact `{"$number": "n/d"}` is the rational it writes (JSONLOGIC.md J3); every other fact is read as data. */
function factOf(fact: Value): Value {
  if (fact instanceof Map && typeof fact.get(NUMBER_MEMBER) === "string") {
    const parts = String(fact.get(NUMBER_MEMBER)).split("/");
    if (parts.length > 2) {
      throw new Error(`a fact of $number holds more than one /: ${parts.join("/")}`);
    }
    const [numerator = "", denominator = "1"] = parts;
    return new Rational(BigInt(numerator), BigInt(denominator));
  }
  return fact;
}

function factsOf(row: Row): ReadonlyMap<string, Value> {
  const facts = ruleValueOf(row.get("facts"));
  if (!(facts instanceof Map)) {
    throw new Error("the facts of a line must be an object");
  }
  return new Map([...facts].map(([name, fact]) => [name, factOf(fact)]));
}

function providerOf(row: Row): JsonLogicProvider | string {
  try {
    return jsonLogicProviderOf(
      textAt(row, "document") ?? "",
      inputsOf(row),
      typeOf(textAt(row, "returns") ?? ""),
    );
  } catch (failure) {
    return failure instanceof InvalidRule ? COMPILE_REFUSED : `crash: ${String(failure)}`;
  }
}

function runOf(provider: JsonLogicProvider, row: Row): string {
  try {
    return canonicalTextOf(runJsonLogic(provider, factsOf(row)));
  } catch (failure) {
    return failure instanceof InvalidRule ? EVALUATE_REFUSED : `crash: ${String(failure)}`;
  }
}

function answeredOf(provider: JsonLogicProvider, row: Row): string {
  const runs = row.get("runs") === null ? 1 : Number(String(row.get("runs") ?? 1));
  const first = runOf(provider, row);
  if (runs === REPEATED_RUNS && runOf(provider, row) !== first) {
    return `two runs differ, the first ${first}`;
  }
  return first;
}

function timedAnswerOf(row: Row): string {
  const start = performance.now();
  const provider = providerOf(row);
  const answered = typeof provider === "string" ? provider : answeredOf(provider, row);
  const elapsed = performance.now() - start;
  return elapsed > MAX_MILLISECONDS_PER_LINE ? `too slow: ${Math.round(elapsed)} ms` : answered;
}

function differenceOf(line: string): JsonLogicDifference | null {
  const row = rowOf(line);
  const expected = expectedTextOf(row) ?? `invalid at ${textAt(row, "invalid")}`;
  const answered = timedAnswerOf(row);
  if (answered === expected) {
    return null;
  }
  return { id: textAt(row, "id") ?? "", label: textAt(row, "label") ?? "", expected, answered };
}

/** The lines on which Node's provider answers otherwise than Java wrote. */
export const jsonLogicDifferencesOf = (lines: readonly string[]): readonly JsonLogicDifference[] =>
  lines.map(differenceOf).filter((difference) => difference !== null);

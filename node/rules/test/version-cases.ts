import {
  canonicalTextOf,
  fingerprintsOf,
  InvalidRule,
  type Json,
  loadVersioned,
  ruleValueOf,
  runVersioned,
  selectorOf,
  type VersionedRules,
} from "../src/index.ts";
import { expectedTextOf, rowOf, textAt } from "./shared-cases.ts";

/** A line whose answer differs from the one it expects. */
export interface VersionDifference {
  readonly id: string;
  readonly label: string;
  readonly expected: string;
  readonly answered: string;
}

type Row = ReadonlyMap<string, Json>;
const Call = { fingerprints: "fingerprints", load: "load", run: "run" } as const;
const SCHEMA_PREFIX = "schema:";
/** The longest time one line may take, as LAWS.md 3.3 bounds a decision; a slower line is a difference. */
const MAX_MILLISECONDS_PER_LINE = 2_000;

function textsOf(member: Json | undefined): Map<string, string> {
  return new Map(member instanceof Map ? [...member].map(([name, text]) => [name, String(text)]) : []);
}

/** JSON text of a mapping with its members sorted, as Java's test writes a load's and a candidates' answer. */
function sortedTextOf(value: Json | ReadonlyMap<string, unknown> | string): string {
  if (!(value instanceof Map)) {
    return JSON.stringify(value);
  }
  const names = [...value.keys()].sort();
  return `{${names.map((name) => `${JSON.stringify(name)}:${sortedTextOf(value.get(name))}`).join(",")}}`;
}

function expectedOf(row: Row): string {
  const invalid = textAt(row, "invalid");
  if (invalid !== null) {
    return `invalid at ${invalid}`;
  }
  return textAt(row, "call") === Call.run
    ? (expectedTextOf(row) ?? "")
    : sortedTextOf(row.get("expected") ?? null);
}

function candidatesOf(documents: ReadonlyMap<string, string>): string {
  const schemas = new Map<string, string>();
  for (const [name, text] of documents) {
    if (name.startsWith(SCHEMA_PREFIX)) {
      schemas.set(name.slice(SCHEMA_PREFIX.length), text);
    } else if (name !== "rules") {
      throw new InvalidRule(`unknown policy document '${name}'`);
    }
  }
  return sortedTextOf(fingerprintsOf(documents.get("rules") ?? "", schemas));
}

const loadTextOf = (release: VersionedRules): string =>
  sortedTextOf(
    new Map<string, unknown>([
      ["pins", release.pins],
      ["release", release.release],
      ["source", release.source],
    ]),
  );

function runTextOf(row: Row, release: VersionedRules): string {
  const plan = selectorOf(release, textAt(row, "selector") ?? "");
  try {
    const facts = ruleValueOf(row.get("facts"));
    if (!(facts instanceof Map)) {
      throw new InvalidRule("expected an object of facts");
    }
    return canonicalTextOf(runVersioned(plan, facts));
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      return "invalid at evaluate";
    }
    throw failure;
  }
}

/** The answer to a line; a refusal of the documents, the pins or the selector is one of compile. */
function answeredOf(row: Row): string {
  const documents = textsOf(row.get("documents"));
  try {
    if (textAt(row, "call") === Call.fingerprints) {
      return candidatesOf(documents);
    }
    const release = loadVersioned(documents, textsOf(row.get("predecessorPins")));
    return textAt(row, "call") === Call.load ? loadTextOf(release) : runTextOf(row, release);
  } catch (failure) {
    return failure instanceof InvalidRule ? "invalid at compile" : `crash: ${String(failure)}`;
  }
}

function differenceOf(row: Row): VersionDifference | null {
  const start = performance.now();
  const answer = answeredOf(row);
  const elapsed = performance.now() - start;
  const answered = elapsed > MAX_MILLISECONDS_PER_LINE ? `too slow: ${Math.round(elapsed)} ms` : answer;
  const expected = expectedOf(row);
  return answered === expected
    ? null
    : { id: textAt(row, "id") ?? "", label: textAt(row, "label") ?? "", expected, answered };
}

const isDifference = (difference: VersionDifference | null): difference is VersionDifference =>
  difference !== null;

/** Every line of a file of VERSIONS.md that Node answers otherwise than the line expects. */
export const versionDifferencesOf = (lines: readonly string[]): readonly VersionDifference[] =>
  lines.map(rowOf).map(differenceOf).filter(isDifference);

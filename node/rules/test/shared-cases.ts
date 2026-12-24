import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { canonicalOf, factsOf, ruleValueOf } from "../src/index.ts";

/** The shared cases of the rules, read where both builds read them. */
export const RULES = fileURLToPath(new URL("../../../conformance/rules/", import.meta.url));
const EXAMPLES = fileURLToPath(new URL("../../../example/", import.meta.url));

/** The libraries that need types from OpenAPI, left out until Node reads it (LAWS.md, section 2). */
export const NEEDS_OPENAPI: ReadonlySet<string> = new Set([
  "collections",
  "renewal",
  "renewal15",
  "renewal20",
]);

export interface SharedCase {
  readonly library: string;
  readonly rule: string;
  readonly label: string;
  readonly facts: unknown;
  readonly expected: string | null;
  readonly invalid: string | null;
}

interface CaseLine {
  readonly library: string;
  readonly rule: string;
  readonly label: string;
  readonly facts: unknown;
  readonly expected?: unknown;
  readonly invalid?: string;
}

function caseOf(line: string): SharedCase {
  // The lines are data of this repository in the form of conformance/rules/README.md.
  const row = factsOf(line) as CaseLine;
  return {
    library: row.library,
    rule: row.rule,
    label: row.label,
    facts: row.facts,
    expected: row.expected === undefined ? null : JSON.stringify(canonicalOf(ruleValueOf(row.expected))),
    invalid: row.invalid ?? null,
  };
}

export const linesOf = (file: string): readonly string[] =>
  readFileSync(`${RULES}${file}`, "utf8")
    .split("\n")
    .filter((line) => line.trim().length > 0);

export const casesOf = (file: string): readonly SharedCase[] => linesOf(file).map(caseOf);

interface Variant {
  readonly base: string;
  readonly changes: readonly { readonly find: string; readonly replace: string }[];
}

function variantOf(documents: ReadonlyMap<string, string>, variant: Variant): string {
  let text = documents.get(variant.base) ?? "";
  for (const change of variant.changes) {
    if (text.indexOf(change.find) < 0 || text.indexOf(change.find) !== text.lastIndexOf(change.find)) {
      throw new Error(`a change of a variant must match once: ${change.find}`);
    }
    text = text.replace(change.find, change.replace);
  }
  return text;
}

const readText = (path: string): string => readFileSync(path, "utf8").replaceAll("\r\n", "\n");

/** The rule documents by library, as Java's RuleExampleData builds them, variants included. */
export function librariesOf(): ReadonlyMap<string, string> {
  const documents = new Map<string, string>();
  for (const name of ["rules", "credit", "collections", "operations"]) {
    documents.set(name, readText(`${RULES}${name}.yaml`));
  }
  documents.set("renewal", readText(`${EXAMPLES}renewal/rules.yaml`));
  documents.set("versions", readText(`${EXAMPLES}versioned-renewal/rules.yaml`));
  const variants: Record<string, Variant> = JSON.parse(readText(`${RULES}variants.json`));
  for (const [name, variant] of Object.entries(variants)) {
    documents.set(name, variantOf(documents, variant));
  }
  return documents;
}

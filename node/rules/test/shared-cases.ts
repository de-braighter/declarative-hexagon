import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import {
  canonicalTextOf,
  type Json,
  jsonOf,
  ruleValueOf,
  type SchemaTypes,
  schemaTypesOf,
} from "../src/index.ts";

/** The shared cases of the rules, read where both builds read them. */
export const RULES = fileURLToPath(new URL("../../../conformance/rules/", import.meta.url));
export const EXAMPLES = fileURLToPath(new URL("../../../example/", import.meta.url));

export interface SharedCase {
  readonly library: string;
  readonly rule: string;
  readonly label: string;
  readonly facts: unknown;
  readonly expected: string | null;
  readonly invalid: string | null;
}

/** One line of a file of shared cases, read in order, so the fields of an expected record keep theirs. */
export function rowOf(line: string): ReadonlyMap<string, Json> {
  const row = jsonOf(line);
  if (!(row instanceof Map)) {
    throw new Error(`a line of shared cases must be an object: ${line}`);
  }
  return row;
}

/** The text of a member of a line, or null when the line has none. */
export function textAt(row: ReadonlyMap<string, Json>, name: string): string | null {
  const member = row.get(name);
  return typeof member === "string" ? member : null;
}

/** The expected value of a line as canonical JSON text, or null when the line expects a refusal. */
export function expectedTextOf(row: ReadonlyMap<string, Json>): string | null {
  return row.has("expected") ? canonicalTextOf(ruleValueOf(row.get("expected"))) : null;
}

function caseOf(line: string): SharedCase {
  const row = rowOf(line);
  return {
    library: textAt(row, "library") ?? "",
    rule: textAt(row, "rule") ?? "",
    label: textAt(row, "label") ?? "",
    facts: row.get("facts"),
    expected: expectedTextOf(row),
    invalid: textAt(row, "invalid"),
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

/** The OpenAPI documents that the libraries' schema references name, as Java's RuleExampleData names them. */
export const exampleSchemas = (): SchemaTypes =>
  schemaTypesOf(
    new Map([
      ["shop", readText(`${EXAMPLES}shop/openapi.yaml`)],
      ["library", readText(`${EXAMPLES}library/openapi.yaml`)],
      ["billing", readText(`${RULES}invoices.openapi.yaml`)],
      ["openapi", readText(`${EXAMPLES}renewal/openapi.yaml`)],
    ]),
  );

import { readFileSync } from "node:fs";
import {
  canonicalTextOf,
  checkpointAfter,
  isRefusal,
  type Json,
  type Plan,
  plansOf,
  resultOfCheckpoint,
  resultOfPages,
  ruleValueOf,
  schemaTypesOf,
  type Value,
} from "../src/index.ts";
import { exampleSchemas, librariesOf, RULES, rowOf, textAt } from "./shared-cases.ts";

/** A call of a line that answers otherwise than the line expects. */
export interface PageDifference {
  readonly id: string;
  readonly label: string;
  readonly call: number;
  readonly expected: string;
  readonly answered: string;
}

type Row = ReadonlyMap<string, Json>;

const pageOf = (json: Json | undefined): ReadonlyMap<string, Value> => {
  const value = ruleValueOf(json);
  if (!(value instanceof Map)) {
    throw new Error("a page must be an object");
  }
  return value;
};

const listAt = (row: Row, name: string): readonly Json[] => {
  const member = row.get(name);
  return Array.isArray(member) ? member : [];
};

const mapAt = (row: Row, name: string): Row => {
  const member = row.get(name);
  return member instanceof Map ? member : new Map();
};

function ownPlansOf(row: Row): ReadonlyMap<string, Plan> {
  const document = mapAt(row, "document");
  const sources = new Map([...mapAt(document, "schemas")].map(([name, text]) => [name, String(text)]));
  const plans = plansOf(textAt(document, "text") ?? "", schemaTypesOf(sources));
  if (isRefusal(plans)) {
    throw new Error(`a document of pages.jsonl must compile: ${plans.message}`);
  }
  return plans;
}

const libraryPlans = new Map<string, ReadonlyMap<string, Plan>>();

function libraryPlansOf(name: string): ReadonlyMap<string, Plan> {
  const known = libraryPlans.get(name);
  if (known !== undefined) {
    return known;
  }
  const plans = plansOf(librariesOf().get(name) ?? "", exampleSchemas());
  if (isRefusal(plans)) {
    throw new Error(`the library ${name} must compile`);
  }
  libraryPlans.set(name, plans);
  return plans;
}

const checkpointAt = (call: Row): string | null => textAt(call, "checkpoint");

/** The answer of one call: canonical JSON of a value, a checkpoint as a JSON text, or the refusal. */
function answerOf(plan: Plan, call: Row): string {
  const kind = textAt(call, "call");
  try {
    if (kind === "batches") {
      return canonicalTextOf(resultOfPages(plan, listAt(call, "pages").map(pageOf)));
    }
    if (kind === "advance") {
      return JSON.stringify(checkpointAfter(plan, checkpointAt(call), pageOf(call.get("page"))));
    }
    return canonicalTextOf(resultOfCheckpoint(plan, checkpointAt(call)));
  } catch (failure) {
    if (failure instanceof Error && failure.name === "InvalidRule") {
      return "invalid at evaluate";
    }
    return `crash: ${String(failure)}`;
  }
}

function expectedOf(call: Row): string {
  if (call.has("invalid")) {
    return `invalid at ${textAt(call, "invalid")}`;
  }
  const expected = call.get("expected");
  return typeof expected === "string" ? JSON.stringify(expected) : canonicalTextOf(ruleValueOf(expected));
}

function lineDifferencesOf(line: string): readonly PageDifference[] {
  const row = rowOf(line);
  const library = textAt(row, "library");
  const plans = library === null ? ownPlansOf(row) : libraryPlansOf(library);
  const differences: PageDifference[] = [];
  listAt(row, "calls").forEach((json, position) => {
    const call = json instanceof Map ? json : new Map<string, Json>();
    const plan = plans.get(textAt(call, "rule") ?? textAt(row, "rule") ?? "");
    const answered = plan === undefined ? "no rule" : answerOf(plan, call);
    const expected = expectedOf(call);
    if (answered !== expected) {
      differences.push({
        id: textAt(row, "id") ?? "",
        label: textAt(row, "label") ?? "",
        call: position,
        expected,
        answered,
      });
    }
  });
  return differences;
}

export const pagesText = (): string => readFileSync(`${RULES}pages.jsonl`, "utf8");

/** Every call of pages.jsonl that answers otherwise than Java's oracle wrote. */
export const pageDifferencesOf = (text: string): readonly PageDifference[] =>
  text
    .split("\n")
    .filter((line) => line.length > 0)
    .flatMap(lineDifferencesOf);

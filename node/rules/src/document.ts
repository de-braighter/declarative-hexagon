import { type Document, isScalar, parseDocument, Scalar, visit } from "yaml";
import { InvalidRule, require } from "./invalid.ts";
import { checkSource, MAX_COLLECTION_ALIASES } from "./source.ts";

/** A YAML document as Java's RuleYaml reads it: every scalar stays text, aliases are expanded. */
export type Data = string | readonly Data[] | ReadonlyMap<string, Data>;

const isMapping = (data: Data): data is ReadonlyMap<string, Data> => data instanceof Map;

function mappingOf(raw: Map<unknown, unknown>, active: Set<unknown>): Data {
  const entries = new Map<string, Data>();
  for (const [key, item] of raw) {
    require(typeof key === "string", "expected a scalar for mapping key");
    entries.set(key, dataOf(item, active));
  }
  return entries;
}

function collectionOf(raw: object, active: Set<unknown>): Data {
  if (Array.isArray(raw)) {
    return raw.map((item: unknown) => dataOf(item, active));
  }
  require(raw instanceof Map, "unsupported YAML node");
  return mappingOf(raw, active);
}

function dataOf(raw: unknown, active: Set<unknown>): Data {
  require(raw !== null && raw !== undefined, "empty document");
  if (typeof raw === "string") {
    return raw;
  }
  require(typeof raw === "object" && !active.has(raw), "recursive YAML alias");
  active.add(raw);
  try {
    return collectionOf(raw, active);
  } finally {
    active.delete(raw);
  }
}

const isFlowScalar = (node: Scalar): boolean =>
  node.type === Scalar.PLAIN || node.type === Scalar.QUOTE_SINGLE || node.type === Scalar.QUOTE_DOUBLE;

/** Refuses a quoted or plain scalar over several lines, which YAML 1.1 and 1.2 fold apart. */
function checkScalars(document: Document, source: string): void {
  let aliases = 0;
  visit(document, {
    Scalar(_key, node) {
      const [start, end] = node.range ?? [0, 0];
      require(!isFlowScalar(node) || !/[\r\n]/.test(source.slice(start, end)), "a scalar over several lines");
    },
    Alias(_key, node) {
      aliases += isScalar(node.resolve(document)) ? 0 : 1;
    },
  });
  require(aliases <= MAX_COLLECTION_ALIASES, `more than ${MAX_COLLECTION_ALIASES} aliases to collections`);
}

function parsedOf(source: string): unknown {
  const document = parseDocument(source, { schema: "failsafe", uniqueKeys: true });
  require(document.errors.length === 0, document.errors[0]?.message ?? "unreadable YAML");
  checkScalars(document, source);
  return document.toJS({ mapAsMap: true, maxAliasCount: -1 });
}

/** Reads a rule document in the subset of YAML of docs/rules.md. A key twice and a recursive alias are refused. */
export function documentOf(source: string): ReadonlyMap<string, Data> {
  checkSource(source);
  let raw: unknown;
  try {
    raw = parsedOf(source);
  } catch (failure) {
    throw failure instanceof InvalidRule ? failure : new InvalidRule(String(failure));
  }
  return mappingIn(dataOf(raw, new Set()), "document");
}

export function mappingIn(data: Data | undefined, where: string): ReadonlyMap<string, Data> {
  require(data !== undefined && isMapping(data), `expected a mapping for ${where}`);
  return data;
}

export function sequenceIn(data: Data | undefined, where: string): readonly Data[] {
  require(data !== undefined && Array.isArray(data), `expected an array for ${where}`);
  return data;
}

export function textIn(data: Data | undefined, where: string): string {
  require(typeof data === "string", `expected a scalar for ${where}`);
  return data;
}

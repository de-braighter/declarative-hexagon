import {
  type Document,
  isCollection,
  isPair,
  isScalar,
  parseDocument,
  Scalar,
  visit,
  type YAMLMap,
  type YAMLSeq,
} from "yaml";
import { InvalidRule, require } from "./invalid.ts";
import { checkSource, MAX_COLLECTION_ALIASES, MAX_COLLECTION_NESTING } from "./source.ts";

/** A YAML document as Java's RuleYaml reads it: every scalar stays text, aliases are expanded. */
export type Data = string | readonly Data[] | ReadonlyMap<string, Data>;

export const isMapping = (data: Data): data is ReadonlyMap<string, Data> => data instanceof Map;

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
    Map(_key, node, path) {
      checkFlowChildren(node, source);
      checkNesting(path);
    },
    Seq(_key, node, path) {
      checkFlowChildren(node, source);
      checkNesting(path);
    },
    Alias(_key, node) {
      aliases += isScalar(node.resolve(document)) ? 0 : 1;
    },
  });
  require(aliases <= MAX_COLLECTION_ALIASES, `more than ${MAX_COLLECTION_ALIASES} aliases to collections`);
}

/** Refuses collections nested deeper than SnakeYAML's default admits, as Java reads them (BOUNDS.md, §3.3). */
// A nesting of many thousand levels overflows the stack of the yaml package before this check runs. The
// package reports that as an error of the parse, so the document is still refused at compile.
function checkNesting(ancestors: readonly unknown[]): void {
  const depth = ancestors.filter(isCollection).length + 1;
  require(depth <= MAX_COLLECTION_NESTING, `collections nested deeper than ${MAX_COLLECTION_NESTING} levels`);
}

/** Refuses a flow collection over several lines, which YAML 1.1 and 1.2 indent apart. */
function checkFlowLines(node: unknown, source: string): void {
  if (isCollection(node) && node.flow) {
    const [start, end] = node.range ?? [0, 0];
    require(!/[\r\n]/.test(source.slice(start, end)), "a flow collection over several lines");
  }
}

/**
 * Checks the flow collections that a block collection holds. A flow collection at the root, as in a JSON
 * document, may span lines: both readers indent it alike.
 */
function checkFlowChildren(node: YAMLMap | YAMLSeq, source: string): void {
  if (node.flow) {
    return;
  }
  for (const item of node.items) {
    checkFlowLines(isPair(item) ? item.value : item, source);
  }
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

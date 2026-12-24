import { parse } from "yaml";
import { InvalidRule, require } from "./invalid.ts";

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

function dataOf(raw: unknown, active: Set<unknown>): Data {
  require(raw !== null && raw !== undefined, "empty document");
  if (typeof raw === "string") {
    return raw;
  }
  require(!active.has(raw), "recursive YAML alias");
  active.add(raw);
  try {
    if (Array.isArray(raw)) {
      return raw.map((item: unknown) => dataOf(item, active));
    }
    require(raw instanceof Map, "unsupported YAML node");
    return mappingOf(raw, active);
  } finally {
    active.delete(raw);
  }
}

/** Reads a rule document. A key twice and a recursive alias are refused. */
export function documentOf(source: string): ReadonlyMap<string, Data> {
  let raw: unknown;
  try {
    raw = parse(source, { schema: "failsafe", mapAsMap: true, uniqueKeys: true });
  } catch (failure) {
    throw new InvalidRule(failure instanceof Error ? failure.message : "unreadable YAML");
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

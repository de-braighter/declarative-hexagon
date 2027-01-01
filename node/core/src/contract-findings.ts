import type { Access } from "./access.ts";
import { type ContractReading, targetOf } from "./contract-document.ts";
import type { CollectionFindings } from "./contract-entry.ts";
import { checkPathParameter } from "./contract-operation.ts";
import { elementsOf, type Json, memberOf, membersOf } from "./json.ts";
import { OperationSet } from "./operation.ts";

const METHODS = new Set(["get", "put", "post", "delete", "options", "head", "patch", "trace"]);

const emptyFindings = (): CollectionFindings => ({
  operations: new OperationSet(),
  schemaNames: new Set(),
  parameters: new Map(),
  inputs: new Map(),
  togethers: new Map(),
  accesses: new Map<string, Access>(),
  words: new Map<string, string>(),
  conditional: new OperationSet(),
});

export const findingsAt = (
  findings: Map<string, CollectionFindings>,
  collection: string,
): CollectionFindings => {
  const found = findings.get(collection) ?? emptyFindings();
  findings.set(collection, found);
  return found;
};

/** What a path says by its methods. What it says for all of them at once is reported. */
export const methodsOf = (
  reading: ContractReading,
  path: string,
  item: Json,
): readonly (readonly [string, Json])[] => {
  for (const parameter of elementsOf(memberOf(item, "parameters"))) {
    checkPathParameter(reading, path, targetOf(reading, parameter));
  }
  if (memberOf(item, "$ref") !== undefined) {
    reading.problems.push(`${path}: $ref is not supported here`);
  }
  return membersOf(item).filter(([name]) => METHODS.has(name));
};

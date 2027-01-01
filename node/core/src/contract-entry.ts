import type { Access } from "./access.ts";
import { type ContractReading, listText, targetOf } from "./contract-document.ts";
import { answersTag, changesItem, type Input, propertiesOf, withComponents } from "./contract-operation.ts";
import { documentTypesOf } from "./document-types.ts";
import { isObject, isTrueAt, type Json, type JsonObject, memberOf, membersOf, textAt } from "./json.ts";
import { type Operation, OperationSet, Operations, segmentOf } from "./operation.ts";
import { SchemaType } from "./schema-type.ts";
import type { Together } from "./together.ts";

/** The protection against changes by several callers at once, as the contract declares it. */
export interface Versioning {
  /** Whether reading an item answers an ETag. */
  readonly answered: boolean;
  /** Whether every change of an item needs the header If-Match. */
  readonly expected: boolean;
}

export const NO_VERSIONING: Versioning = { answered: false, expected: false };

/** One resource as the contract offers it. */
export interface Entry {
  readonly name: string;
  readonly operations: OperationSet;
  readonly schema: JsonObject;
  readonly properties: ReadonlyMap<string, Json>;
  readonly parameters: ReadonlyMap<string, JsonObject>;
  readonly countsTotal: boolean;
  readonly versioning: Versioning;
  readonly accesses: ReadonlyMap<string, Access>;
  /** What the contract says of an operation in words, by its name, where it says anything. */
  readonly words: ReadonlyMap<string, string>;
  /** The media types beside application/json that the contract declares for reading one item, in its order. */
  readonly documentTypes: readonly string[];
  /** The inputs of the actions by segment, such as approve. */
  readonly inputs: ReadonlyMap<string, Input>;
  /** The actions that one call does with several items, by segment. */
  readonly togethers: ReadonlyMap<string, Together>;
}

/** The entry with these operations beside its own. */
export const withOperations = (entry: Entry, more: readonly Operation[]): Entry => {
  const operations = new OperationSet();
  for (const operation of [...entry.operations.values(), ...more]) {
    operations.add(operation);
  }
  return { ...entry, operations };
};

/** What the paths of one collection say, before it becomes an entry. */
export interface CollectionFindings {
  readonly operations: OperationSet;
  readonly schemaNames: Set<string>;
  parameters: ReadonlyMap<string, JsonObject>;
  readonly inputs: Map<string, Input>;
  readonly togethers: Map<string, Together>;
  readonly accesses: Map<string, Access>;
  readonly words: Map<string, string>;
  readonly conditional: OperationSet;
}

/** The pattern of the path of one item of a collection, such as /things/{id}. */
const itemPathOf = (collection: string): RegExp =>
  new RegExp(`^${collection.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}/\\{[^/{}]+\\}$`);

/** The entry of a collection; undefined, and a problem, if its item schema does not do. */
export const entryOf = (
  reading: ContractReading,
  path: string,
  found: CollectionFindings,
): Entry | undefined => {
  const names = [...found.schemaNames].sort();
  const name = names[0];
  if (names.length !== 1 || name === undefined) {
    reading.problems.push(`${path}: all operations must use the same item schema, found ${listText(names)}`);
    return undefined;
  }
  const schema = schemaOf(reading, name);
  const properties = propertiesOf(reading, schema);
  const id = properties.get("id");
  if (id === undefined || !isTrueAt(id, "readOnly") || textAt(id, "type") !== SchemaType.string) {
    reading.problems.push(`${path}: the item schema needs a read-only string property 'id'`);
    return undefined;
  }
  const paths = memberOf(reading.document, "paths");
  const list = targetOf(
    reading,
    memberOf(memberOf(memberOf(memberOf(paths, path), "get"), "responses"), "200"),
  );
  return {
    name,
    operations: found.operations,
    schema,
    properties,
    parameters: found.parameters,
    countsTotal: memberOf(memberOf(list, "headers"), "X-Total-Count") !== undefined,
    versioning: versioningOf(reading, path, found),
    accesses: found.accesses,
    words: found.words,
    documentTypes: found.operations.has(Operations.read)
      ? documentTypesOf(reading, readOf(reading, path))
      : [],
    inputs: found.inputs,
    togethers: found.togethers,
  };
};

const versioningOf = (reading: ContractReading, path: string, found: CollectionFindings): Versioning => {
  const isRead = found.operations.has(Operations.read);
  const versioning = {
    answered: isRead && answersTag(reading, readOf(reading, path), Operations.read),
    expected: found.conditional.size > 0,
  };
  // One change without the condition is enough to overwrite what somebody else has done.
  const unprotected = found.operations
    .values()
    .filter((operation) => changesItem(operation) && !found.conditional.has(operation));
  if (versioning.expected && unprotected.length > 0) {
    const segments = listText(unprotected.map(segmentOf));
    reading.problems.push(`${path}: If-Match is missing for ${segments}, other changes need it`);
  }
  if (!versioning.answered && versioning.expected) {
    reading.problems.push(
      `${path}: If-Match needs an ETag, which reading one item has to declare as a header`,
    );
  }
  return versioning;
};

const readOf = (reading: ContractReading, collection: string): Json | undefined => {
  const onItem = itemPathOf(collection);
  const found = membersOf(memberOf(reading.document, "paths")).find(([path]) => onItem.test(path));
  return memberOf(found?.[1], "get");
};

const schemaOf = (reading: ContractReading, name: string): JsonObject => {
  const found = memberOf(memberOf(memberOf(reading.document, "components"), "schemas"), name);
  // Keeps "#/components/schemas/..." references inside the schema resolvable.
  return withComponents(reading, isObject(found) ? found : {});
};

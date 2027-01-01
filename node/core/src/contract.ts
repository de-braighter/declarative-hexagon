import { accessOf } from "./access.ts";
import { type ContractReading, targetOf } from "./contract-document.ts";
import { type CollectionFindings, type Entry, entryOf } from "./contract-entry.ts";
import { findingsAt, methodsOf } from "./contract-findings.ts";
import {
  answersTag,
  type Input,
  inputOf,
  listParametersOf,
  needsIfMatch,
  schemaNamesOf,
} from "./contract-operation.ts";
import { type Json, memberOf, membersOf } from "./json.ts";
import {
  actionNamed,
  crudOperationOf,
  HttpMethod,
  isCrud,
  type Operation,
  Operations,
  segmentOf,
} from "./operation.ts";
import { wordsOf } from "./operation-words.ts";
import { type PlaceOfTogether, placeOfTogether, togetherOf } from "./together.ts";

/** An action on an item, such as /things/{id}/approve. */
const ACTION = /^(.+)\/\{[^/{}]+\}\/([a-z][A-Za-z0-9]*)$/;
const ON_ITEM = /^.+\/\{[^/{}]+\}$/;

/** The resources of a plain OpenAPI document by collection path; everything that is not CRUD becomes a problem. */
export const entriesOf = (document: Json, problems: string[]): ReadonlyMap<string, Entry> => {
  const reading: ContractReading = { document, problems };
  const findings = new Map<string, CollectionFindings>();
  for (const [path, item] of membersOf(memberOf(document, "paths"))) {
    readPath(reading, findings, path, item);
  }
  const entries = new Map<string, Entry>();
  for (const [path, found] of [...findings.entries()].sort(([first], [second]) =>
    compareTexts(first, second),
  )) {
    const entry = entryOf(reading, path, found);
    if (entry !== undefined) {
      entries.set(path, entry);
    }
  }
  return entries;
};

const compareTexts = (first: string, second: string): number => {
  if (first === second) {
    return 0;
  }
  return first < second ? -1 : 1;
};

const collectionOf = (path: string, action: RegExpExecArray | null, isOnItem: boolean): string => {
  if (action !== null) {
    return action[1] ?? "";
  }
  return isOnItem ? path.slice(0, path.lastIndexOf("/")) : path;
};

const readPath = (
  reading: ContractReading,
  findings: Map<string, CollectionFindings>,
  path: string,
  item: Json,
): void => {
  const together = placeOfTogether(reading.document, path);
  if (together !== undefined) {
    readTogether(reading, findings, path, item, together);
    return;
  }
  const action = ACTION.exec(path);
  const isOnItem = ON_ITEM.test(path);
  const collection = collectionOf(path, action, isOnItem);
  if (collection.includes("{") || collection.length < 2) {
    reading.problems.push(
      `${path}: only paths like /things, /things/{id} and /things/{id}/action are supported`,
    );
    return;
  }
  const found = findingsAt(findings, collection);
  for (const [method, node] of methodsOf(reading, path, item)) {
    const where = `${method.toUpperCase()} ${path}`;
    const operation = operationOf(method, action, isOnItem);
    if (operation === undefined) {
      reading.problems.push(`${where}: neither a CRUD operation nor an action`);
    } else if (operation.isAction && isCrud(operation.name)) {
      // A hook point such as usecase.beforeCreate, and a tool of an agent, would not know which of the two it is.
      reading.problems.push(`${where}: an action must not have the name of a CRUD operation`);
    } else {
      readOperation(reading, found, where, operation, node);
    }
  }
};

/** An action with several items, such as /things/approve beside /things/{id}/approve. */
const readTogether = (
  reading: ContractReading,
  findings: Map<string, CollectionFindings>,
  path: string,
  item: Json,
  place: PlaceOfTogether,
): void => {
  const found = findingsAt(findings, place.collection);
  for (const [method, node] of methodsOf(reading, path, item)) {
    const where = `${method.toUpperCase()} ${path}`;
    if (method !== HttpMethod.post) {
      reading.problems.push(`${where}: an action with several items is a POST`);
      continue;
    }
    const { together, schemaNames } = togetherOf(reading, where, place, node);
    for (const name of schemaNames) {
      found.schemaNames.add(name);
    }
    if (together !== undefined) {
      found.togethers.set(place.action, together);
    }
  }
};

const operationOf = (
  method: string,
  action: RegExpExecArray | null,
  isOnItem: boolean,
): Operation | undefined => {
  if (action === null) {
    return crudOperationOf(method, isOnItem);
  }
  return method === HttpMethod.post ? actionNamed(action[2] ?? "") : undefined;
};

const readOperation = (
  reading: ContractReading,
  found: CollectionFindings,
  where: string,
  operation: Operation,
  node: Json,
): void => {
  found.operations.add(operation);
  if (found.accesses.has(operation.name)) {
    reading.problems.push(`${where}: another path of the contract is the same operation`);
  }
  found.accesses.set(operation.name, accessOf(reading, where, node));
  const said = wordsOf(node);
  if (said !== "") {
    found.words.set(operation.name, said);
  }
  if (operation.name === Operations.list.name) {
    found.parameters = listParametersOf(reading, where, node);
  } else if (needsIfMatch(reading, where, operation, node)) {
    found.conditional.add(operation);
  }
  if (operation.name !== Operations.read.name && answersTag(reading, node, operation)) {
    reading.problems.push(`${where}: only reading one item answers an ETag`);
  }
  readBody(reading, found, where, operation, node);
  for (const name of schemaNamesOf(reading, where, operation, node)) {
    found.schemaNames.add(name);
  }
};

const readBody = (
  reading: ContractReading,
  found: CollectionFindings,
  where: string,
  operation: Operation,
  node: Json,
): void => {
  const body = memberOf(node, "requestBody");
  if (operation.isAction && body !== undefined) {
    const input: Input | undefined = inputOf(reading, where, targetOf(reading, body));
    if (input !== undefined) {
      found.inputs.set(segmentOf(operation), input);
    }
  } else if (!operation.takesItem && body !== undefined) {
    reading.problems.push(`${where}: a request body is not supported here`);
  }
};

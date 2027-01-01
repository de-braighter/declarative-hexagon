import type { Channel } from "./channels.ts";
import { type Entry, NO_VERSIONING } from "./contract-entry.ts";
import { isObject, type Json, memberOf, membersOf } from "./json.ts";
import { OperationSet, operationNamed } from "./operation.ts";
import { itemNameOf } from "./resource.ts";
import { CHANGES } from "./resource-checks.ts";
import type { Special } from "./special.ts";

const rankOf = (action: string): number =>
  CHANGES.includes(action) ? CHANGES.indexOf(action) : CHANGES.length;

/**
 * Without an OpenAPI contract, a resource is what its messages say: an item has the form of the message that
 * brings it, and the operations are the ones that messages call. Undefined, and a problem, if no message brings it.
 */
export const messagesEntryOf = (
  path: string,
  special: Special,
  channels: ReadonlyMap<string, Channel>,
  problems: string[],
): Entry | undefined => {
  const [first] = [...special.receive.entries()].sort(([, one], [, other]) => rankOf(one) - rankOf(other));
  const schema = first === undefined ? undefined : channels.get(first[0])?.payload;
  if (!isObject(schema)) {
    problems.push(
      `${path}: without an OpenAPI contract it has to receive a message of the AsyncAPI contract`,
    );
    return undefined;
  }
  const operations = new OperationSet();
  for (const name of [...special.receive.values(), ...special.actions.keys()]) {
    operations.add(operationNamed(name));
  }
  const properties = new Map<string, Json>(
    membersOf(memberOf(schema, "properties")).filter(([, property]) => isObject(property)),
  );
  return {
    name: itemNameOf(path),
    operations,
    schema,
    properties,
    parameters: new Map(),
    countsTotal: false,
    versioning: NO_VERSIONING,
    accesses: new Map(),
    words: new Map(),
    documentTypes: [],
    inputs: new Map(),
    togethers: new Map(),
  };
};

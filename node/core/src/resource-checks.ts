import type { Channel } from "./channels.ts";
import { listText } from "./contract-document.ts";
import { type Entry, withOperations } from "./contract-entry.ts";
import { hookPointOf, Layer, QUERY_HOOK } from "./hook-point.ts";
import { elementTextsOf, memberOf, sizeOf, textAt } from "./json.ts";
import { Operations, operationNamed, segmentOf } from "./operation.ts";
import { DefaultPart, type Parts } from "./resource.ts";
import type { Special } from "./weave-file.ts";

/** What every check of one resource reads. */
export interface ResourceReading {
  readonly path: string;
  readonly http: boolean;
  readonly entry: Entry;
  readonly special: Special;
  readonly parts: Parts;
  readonly channels: ReadonlyMap<string, Channel>;
  /** The entries of the resources whose items the start keeps, which a rule may ask. */
  readonly keptEntries: ReadonlyMap<string, Entry>;
  readonly problems: string[];
}

/** The changes that a message may bring, in their order. */
export const Change = { create: "create", update: "update", delete: "delete" } as const;
export type Change = (typeof Change)[keyof typeof Change];
export const CHANGES: readonly string[] = Object.values(Change);

/**
 * The entry with every operation that a caller reaches, whether by the contract or by a message: receive creates,
 * updates and deletes through the same use cases, also where the contract does not offer the operation.
 */
export const reachedEntryOf = ({ entry, special }: ResourceReading): Entry =>
  withOperations(
    entry,
    [...special.receive.values()].filter((name) => CHANGES.includes(name)).map(operationNamed),
  );

export const checkHooks = (reading: ResourceReading): void => {
  const { path, parts, problems } = reading;
  const { operations } = reachedEntryOf(reading);
  for (const key of reading.special.hooks.keys()) {
    const point = hookPointOf(key);
    if (key === QUERY_HOOK) {
      if (parts.driven !== DefaultPart.driven) {
        problems.push(`${path}: hook ${key} has no effect with driven adapter '${parts.driven}'`);
      }
    } else if (point === undefined) {
      problems.push(`${path}: there is no hook point '${key}'`);
    } else if (
      !operations.has(point.operation) &&
      (point.layer !== Layer.driven || point.operation.isAction)
    ) {
      // The driven adapter is different: it also reads before an update or a delete.
      problems.push(`${path}: hook ${key} has no effect, because the contract has no such operation`);
    }
  }
};

/** The actions of the contract and of the weave file must be the same, and their states must exist. */
export const checkActions = (reading: ResourceReading): void => {
  const { path, special, problems } = reading;
  const offered = new Set(
    reading.entry.operations
      .values()
      .filter((operation) => operation.isAction)
      .map(segmentOf),
  );
  for (const action of [...offered].sort()) {
    // Without a contract an unknown action can only come from receive, where it is reported.
    if (reading.http && !special.actions.has(action)) {
      problems.push(`${path}: action '${action}' is in the contract, but has no entry under actions`);
    }
  }
  for (const action of special.actions.keys()) {
    if (!offered.has(action)) {
      problems.push(
        `${path}: action '${action}' is not in the contract, expected POST ${path}/{id}/${action}`,
      );
    }
  }
  if (special.actions.size === 0) {
    if (special.state !== undefined) {
      problems.push(`${path}: state has no effect without actions`);
    }
    return;
  }
  checkStates(reading);
};

const checkStates = (reading: ResourceReading): void => {
  const { path, special, problems } = reading;
  const property = special.state === undefined ? undefined : reading.entry.properties.get(special.state);
  if (property === undefined || sizeOf(memberOf(property, "enum")) === 0) {
    problems.push(`${path}: actions need 'state', the name of a property with an enum`);
    return;
  }
  const states = elementTextsOf(memberOf(property, "enum"));
  if (!states.includes(textAt(property, "default"))) {
    problems.push(`${path}: property '${special.state ?? ""}' needs a default, the state of a new item`);
  }
  for (const [action, transition] of special.actions) {
    for (const state of [...transition.from, transition.to].filter((named) => !states.includes(named))) {
      problems.push(
        `${path}: action '${action}' names the state '${state}', the contract knows ${listText(states)}`,
      );
    }
  }
};

/** Which operation sends to which channel, by the operation's name. */
export const sendOf = (reading: ResourceReading): ReadonlyMap<string, string> => {
  const send = new Map<string, string>();
  for (const [name, channel] of reading.special.send) {
    const operation = operationNamed(name);
    const isRead = operation.name === Operations.list.name || operation.name === Operations.read.name;
    if (!reading.entry.operations.has(operation) || isRead) {
      reading.problems.push(
        `${reading.path}: send: '${name}' is not a create, update, delete or action of the contract`,
      );
    } else if (reading.channels.get(channel)?.send !== true) {
      reading.problems.push(`${reading.path}: send: the AsyncAPI contract does not send on '${channel}'`);
    } else {
      send.set(operation.name, channel);
    }
  }
  return send;
};

export const checkReceive = (reading: ResourceReading): void => {
  const { path, special, problems } = reading;
  for (const address of special.required.keys()) {
    if (!special.receive.has(address)) {
      problems.push(`${path}: required: '${address}' is not a message this resource receives`);
    }
  }
  for (const [channel, action] of special.receive) {
    if (!special.actions.has(action) && !CHANGES.includes(action)) {
      problems.push(
        `${path}: receive: '${action}' is neither create, update, delete nor an action of this resource`,
      );
    }
    if (reading.entry.inputs.get(action)?.isRequired === true) {
      problems.push(`${path}: receive: a message cannot give the input that '${action}' requires`);
    }
    const known = reading.channels.get(channel);
    if (known === undefined || !known.receive) {
      problems.push(`${path}: receive: the AsyncAPI contract does not receive on '${channel}'`);
    } else if (memberOf(memberOf(known.payload, "properties"), "id") === undefined) {
      problems.push(`${path}: receive: the message on '${channel}' needs the property 'id' to name the item`);
    }
  }
};

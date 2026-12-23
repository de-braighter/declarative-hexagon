import type { Channel } from "./channels.ts";
import { listText } from "./contract-document.ts";
import type { Entry } from "./contract-entry.ts";
import { hookPointOf, Layer, QUERY_HOOK } from "./hook-point.ts";
import { elementsOf, isTrue, type Json, memberOf, sizeOf, textOf } from "./json.ts";
import { Operations, operationNamed, segmentOf } from "./operation.ts";
import { DefaultPart, type Parts } from "./resource.ts";
import { typeOf } from "./schema-type.ts";
import type { Special, Transition } from "./weave-file.ts";

/** What every check of one resource reads. */
export interface ResourceReading {
  readonly path: string;
  readonly http: boolean;
  readonly entry: Entry;
  readonly special: Special;
  readonly parts: Parts;
  readonly channels: ReadonlyMap<string, Channel>;
  readonly problems: string[];
}

/** The changes that a message may bring, in their order. */
export const Change = { create: "create", update: "update", delete: "delete" } as const;
export type Change = (typeof Change)[keyof typeof Change];
export const CHANGES: readonly string[] = Object.values(Change);

export const checkHooks = (reading: ResourceReading): void => {
  const { path, entry, parts, problems } = reading;
  for (const key of reading.special.hooks.keys()) {
    const point = hookPointOf(key);
    if (key === QUERY_HOOK) {
      if (parts.driven !== DefaultPart.driven) {
        problems.push(`${path}: hook ${key} has no effect with driven adapter '${parts.driven}'`);
      }
    } else if (point === undefined) {
      problems.push(`${path}: there is no hook point '${key}'`);
    } else if (
      !entry.operations.has(point.operation) &&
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
  const states = elementsOf(memberOf(property, "enum")).map((state) => textOf(state));
  if (!states.includes(textOf(memberOf(property, "default")))) {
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

/** Every input has to arrive somewhere: in a property that only actions write, or in a hook. */
export const checkInput = (
  reading: ResourceReading,
  action: string,
  transition: Transition,
  inputs: ReadonlyMap<string, Json>,
): void => {
  const where = `${reading.path}: action '${action}'`;
  for (const [target, name] of transition.set) {
    const problem = setProblemOf(reading, target, name, inputs.get(name));
    if (problem !== undefined) {
      reading.problems.push(`${where}: set: ${problem}`);
    }
  }
  const operation = operationNamed(action);
  const isHandwritten =
    reading.parts.usecase !== DefaultPart.usecase ||
    [...reading.special.hooks.keys()].some((key) => hookPointOf(key)?.operation.name === operation.name);
  const used = new Set(transition.set.values());
  for (const name of inputs.keys()) {
    if (!isHandwritten && !used.has(name)) {
      reading.problems.push(`${where}: nothing uses the input '${name}', neither set nor a hook`);
    }
  }
};

const setProblemOf = (
  reading: ResourceReading,
  target: string,
  name: string,
  input: Json | undefined,
): string | undefined => {
  const property = reading.entry.properties.get(target);
  if (input === undefined) {
    return `the request body of the contract has no property '${name}'`;
  }
  if (property === undefined) {
    return `the contract has no property '${target}'`;
  }
  if (target === "id" || target === reading.special.state || !isTrue(memberOf(property, "readOnly"))) {
    return `'${target}' must be a read-only property, but neither the id nor the state`;
  }
  const values = memberOf(property, "enum");
  const isOtherEnum =
    values !== undefined && JSON.stringify(values) !== JSON.stringify(memberOf(input, "enum"));
  return typeOf(input) !== typeOf(property) || isOtherEnum
    ? `'${name}' has other values than '${target}'`
    : undefined;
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

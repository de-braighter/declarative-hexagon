import type { Declarations, Mount } from "./declarations.ts";
import { type MessageShape, messageShapeOf } from "./message-shape.ts";
import { type Operation, operationNamed, segmentOf } from "./operation.ts";
import type { Resource } from "./resource.ts";
import { callsOfResource, closedOperationsOf } from "./resource-calls.ts";
import { sortedOf } from "./sorted.ts";

/** The places that somebody has to fill, by the contract each asks for. */
export const OpenPlace = { http: "http", broker: "broker", store: "store", signIn: "signIn" } as const;
export type OpenPlace = (typeof OpenPlace)[keyof typeof OpenPlace];

/** The places that an application has once, however many parts it is made of. */
const SHARED_PLACES: ReadonlySet<string> = new Set([OpenPlace.http, OpenPlace.broker, OpenPlace.signIn]);

/** A message the application receives from the outside. */
export interface Need {
  readonly address: string;
  /** The resource that receives it, with the names of the parts around it. */
  readonly by: string;
  /** The call that does the same as the message. */
  readonly call: string;
  /** What the weave file says with required, if anything. */
  readonly explicit?: boolean;
}

/** What an application says about itself to the outside, whether it is one weave file or made of others. */
export interface Description {
  readonly calls: Set<string>;
  readonly sends: Set<string>;
  readonly needs: Need[];
  /** Who sends to whom inside, for a reader. */
  readonly wired: readonly string[];
  /** The calls that exist inside and are not offered. */
  readonly hidden: Set<string>;
  /** What somebody has to bring before the application can run. */
  readonly open: Set<string>;
  /** The fields of every message by its address. */
  readonly messages: ReadonlyMap<string, MessageShape>;
}

/** A message is required exactly when no call offered does what it does, unless the weave file says otherwise. */
export const isRequired = (description: Description, need: Need): boolean =>
  need.explicit ?? !description.calls.has(need.call);

/** The addresses that somebody outside must send. */
export const requiredOf = (description: Description): string[] =>
  sortedOf(description.needs.filter((need) => isRequired(description, need)).map((need) => need.address));

/** The addresses the application listens to and can do without. */
export const optionalOf = (description: Description): string[] => {
  const required = new Set(requiredOf(description));
  return sortedOf(description.needs.map((need) => need.address).filter((address) => !required.has(address)));
};

/** What is missing for this application to stand where the contract is asked for. */
export const breaksOf = (description: Description, contract: Description): string[] => {
  const contractNeeds = new Set(contract.needs.map((need) => need.address));
  return [
    ...sortedOf(contract.calls)
      .filter((call) => !description.calls.has(call))
      .map((call) => `the contract offers ${call}, and this application does not`),
    ...sortedOf(contract.sends)
      .filter((address) => !description.sends.has(address))
      .map((address) => `the contract sends ${address}, and this application does not`),
    ...requiredOf(description)
      .filter((address) => !contractNeeds.has(address))
      .map(
        (address) =>
          `this application needs ${address}, and the contract does not say that anybody has to send it`,
      ),
  ];
};

/** The call of an operation on a resource, as a contract writes it. */
export const callOf = (path: string, operation: Operation): string =>
  `${operation.method.toUpperCase()} ${path}${operation.isOnItem ? "/{id}" : ""}${operation.isAction ? `/${segmentOf(operation)}` : ""}`;

const movedOf = (call: string, place: string): string => {
  const space = call.indexOf(" ");
  return call.slice(0, space + 1) + place + call.slice(space + 1);
};

/** A message that goes out, by whom, to be said once more one level up. */
export interface Sent {
  readonly address: string;
  readonly by: string;
}

/** What one weave file gathers before it judges its messages and hides what it hides. */
export interface Gathered {
  readonly calls: Set<string>;
  readonly hidden: Set<string>;
  readonly sent: Sent[];
  readonly received: Need[];
  readonly open: Set<string>;
  readonly messages: Map<string, MessageShape>;
}

export const gatheredOf = (declarations: Declarations, parts: ReadonlyMap<string, Description>): Gathered => {
  const gathered: Gathered = {
    calls: new Set(),
    hidden: new Set(),
    sent: [],
    received: [],
    open: new Set(),
    messages: new Map(),
  };
  for (const resource of declarations.resources.values()) {
    gatherResource(gathered, declarations, resource);
  }
  for (const [address, channel] of declarations.channels) {
    gathered.messages.set(address, messageShapeOf(channel.payload));
  }
  for (const [name, part] of parts) {
    gatherPart(gathered, declarations.parts.get(name), name, part);
  }
  return gathered;
};

const gatherResource = (gathered: Gathered, declarations: Declarations, resource: Resource): void => {
  if (resource.http) {
    for (const operation of callsOfResource(resource)) {
      gathered.calls.add(callOf(resource.path, operation));
    }
    gathered.open.add(OpenPlace.http);
  }
  if (resource.receive.size > 0 || resource.send.size > 0) {
    gathered.open.add(OpenPlace.broker);
  }
  gathered.open.add(OpenPlace.store);
  if (closedOperationsOf(resource).length > 0) {
    gathered.open.add(OpenPlace.signIn);
  }
  for (const address of resource.send.values()) {
    gathered.sent.push({ address, by: resource.path });
  }
  const requiredByAddress = declarations.required.get(resource.path);
  for (const [address, does] of resource.receive) {
    const explicit = requiredByAddress?.get(address);
    const call = callOf(resource.path, operationNamed(does));
    gathered.received.push({
      address,
      by: resource.path,
      call,
      ...(explicit === undefined ? {} : { explicit }),
    });
  }
};

const gatherPart = (gathered: Gathered, mount: Mount | undefined, name: string, part: Description): void => {
  const place = mount?.at ?? "";
  const isOpen = mount?.isOpen === true;
  for (const call of part.calls) {
    gathered.calls.add(movedOf(call, place));
  }
  for (const call of part.hidden) {
    gathered.hidden.add(movedOf(call, place));
  }
  for (const address of part.sends) {
    gathered.sent.push({ address, by: name });
  }
  for (const [address, shape] of part.messages) {
    if (!gathered.messages.has(address)) {
      gathered.messages.set(address, shape);
    }
  }
  for (const slot of part.open) {
    gathered.open.add(SHARED_PLACES.has(slot) ? slot : `${name}.${slot}`);
  }
  if (isOpen) {
    gathered.open.add(name);
  }
  // Whether a part needs a message is the part's affair, so its answer stands one level up.
  for (const need of part.needs) {
    const by = `${name} ${need.by}`;
    gathered.received.push({
      address: need.address,
      by,
      call: movedOf(need.call, place),
      explicit: isRequired(part, need),
    });
  }
};

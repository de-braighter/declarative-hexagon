import {
  channelsInsideOf,
  insideAddressesOf,
  type ReadApplication,
  type Resource,
  resourceInsideOf,
} from "@de-braighter/hexagon-core";
import { type Served, type ServedPlace, type Store, useCasesOf } from "@de-braighter/hexagon-flow";
import {
  type Broker,
  type MessageWitness,
  type Messaging,
  outEventsOf,
  type Post,
  receiveMessages,
  routedBrokerOf,
} from "@de-braighter/hexagon-messages";
import { checkOf, Judged, restDelegateOf } from "@de-braighter/hexagon-rest";
import { type Code, hooksOfPart } from "./code.ts";
import { declaredDocumentsOf } from "./documents/declared-documents.ts";
import { fileFormsOf } from "./documents/file-forms.ts";
import type { DueRounds } from "./due-rounds.ts";
import { ownStoreOf } from "./own-stores.ts";

/** What every file of an application is built with: the brokers they share, the stores and the code. */
export interface BuildInputs {
  readonly broker: Broker;
  /** The broker of the messages that a file hides, which never leave the process. */
  readonly insideBroker: Broker;
  /** What sends the kept messages of a part to its broker, or undefined where its items live in memory. */
  readonly postOf: (part: string, broker: Broker) => Post | undefined;
  /** The store of a resource of the file of a part, by the part's name, "" for the application itself. */
  readonly storeOf: (part: string, resource: Resource) => Store;
  readonly code: Code;
  /** What does the actions that are due by themselves. */
  readonly dueRounds: DueRounds;
  /** Who hears of the messages of a part, where anybody does. */
  readonly witnessOf?: ((part: string) => MessageWitness) | undefined;
}

/**
 * The resources of a checked application, each with its parts, and the applications it is made of. A part without
 * a place adds its own to this one; a part with a place is reached below it. A part does not know that it is a
 * part, so it keeps its own store and its own code, and the messages that a file hides travel under its own name.
 * @param aroundAddressesByAddress the addresses under which the files around this one have hidden their messages
 */
export const servedPlaceOf = (
  application: ReadApplication,
  aroundAddressesByAddress: ReadonlyMap<string, string>,
  inputs: BuildInputs,
): ServedPlace => {
  const insideAddressesByAddress = insideAddressesOf(application, aroundAddressesByAddress);
  const servedByPath = ownServedOf(application, insideAddressesByAddress, inputs);
  const partsByPlace = new Map<string, ServedPlace>();
  for (const [name, part] of application.parts) {
    const served = servedPlaceOf(part, insideAddressesByAddress, inputs);
    const at = application.declarations.parts.get(name)?.at;
    if (at === undefined) {
      for (const [path, servedAtPath] of served.servedByPath) {
        servedByPath.set(path, servedAtPath);
      }
      for (const [place, nested] of served.partsByPlace) {
        partsByPlace.set(place, nested);
      }
    } else {
      partsByPlace.set(at, served);
    }
  }
  return { servedByPath, partsByPlace };
};

const ownServedOf = (
  application: ReadApplication,
  insideAddressesByAddress: ReadonlyMap<string, string>,
  inputs: BuildInputs,
): Map<string, Served> => {
  const hidden = new Set(insideAddressesByAddress.values());
  const broker = routedBrokerOf(inputs.insideBroker, inputs.broker, hidden);
  const post = inputs.postOf(application.name, broker);
  const witness = inputs.witnessOf?.(application.name);
  const messaging: Messaging = {
    part: application.name,
    channels: channelsInsideOf(application.declarations.channels, insideAddressesByAddress),
    broker,
    ...(post === undefined ? {} : { post }),
    ...(witness === undefined ? {} : { witness }),
    // A message is judged as the body of a request is.
    schemaCheckOf: (schema) => checkOf(schema, Judged.body),
  };
  const hooksByName = hooksOfPart(inputs.code, application.name);
  const { documentsByPath } = declaredDocumentsOf(application.declarations);
  const servedByPath = new Map<string, Served>();
  for (const declared of application.declarations.resources.values()) {
    const resource = resourceInsideOf(declared, insideAddressesByAddress);
    const store = inputs.storeOf(application.name, resource);
    const isOwnStore = ownStoreOf(inputs.code, application.name, resource) !== undefined;
    const outEvents = outEventsOf(resource, messaging);
    const useCases = useCasesOf(resource, store, hooksByName, outEvents, isOwnStore);
    receiveMessages(resource, useCases, messaging);
    inputs.dueRounds.add(resource, store, useCases);
    if (resource.http) {
      const documents = documentsByPath.get(resource.path)?.forms ?? fileFormsOf(resource, store);
      servedByPath.set(resource.path, { resource, adapter: restDelegateOf(resource, useCases), documents });
    }
  }
  return servedByPath;
};

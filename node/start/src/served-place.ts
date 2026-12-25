import {
  channelsOn,
  insideOf,
  type ReadApplication,
  type Resource,
  resourceOn,
} from "@de-braighter/hexagon-core";
import { type Hook, type Part, type Store, useCasesOf } from "@de-braighter/hexagon-flow";
import { type Broker, type Messaging, receiveMessages, sendingOf } from "@de-braighter/hexagon-messages";
import { checkOf, Judged, restDelegateOf, type Served, type ServedPlace } from "@de-braighter/hexagon-rest";
import { type Code, hooksOfPart } from "./code.ts";

/** What every file of an application is built with: the broker they share, the stores and the code. */
export interface Building {
  readonly broker: Broker;
  readonly storeOf: (resource: Resource) => Store;
  readonly code: Code;
}

/**
 * The resources of a checked application, each with its parts, and the applications it is made of. A part without
 * a place adds its own to this one; a part with a place is reached below it. A part does not know that it is a
 * part, so it keeps its own store and its own code, and the messages that a file hides travel under its own name.
 * @param around the addresses under which the files around this one have hidden their messages
 */
export const servedPlaceOf = (
  application: ReadApplication,
  around: ReadonlyMap<string, string>,
  building: Building,
): ServedPlace => {
  const inside = insideOf(application, around);
  const servedByPath = ownServedOf(application, inside, building);
  const partsByPlace = new Map<string, ServedPlace>();
  for (const [name, part] of application.parts) {
    const served = servedPlaceOf(part, inside, building);
    const at = application.declarations.parts.get(name)?.at;
    if (at === undefined) {
      for (const [path, one] of served.servedByPath) {
        servedByPath.set(path, one);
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
  inside: ReadonlyMap<string, string>,
  building: Building,
): Map<string, Served> => {
  const messaging: Messaging = {
    channels: channelsOn(application.declarations.channels, inside),
    broker: building.broker,
    // A message is judged as the body of a request is.
    schemaCheckOf: (schema) => checkOf(schema, Judged.body),
  };
  const hooksByName = hooksOfPart(building.code, application.name);
  const servedByPath = new Map<string, Served>();
  for (const declared of application.declarations.resources.values()) {
    const resource = resourceOn(declared, inside);
    const useCases = servedUseCasesOf(resource, building.storeOf(resource), messaging, hooksByName);
    receiveMessages(resource, useCases, messaging);
    if (resource.http) {
      servedByPath.set(resource.path, { resource, adapter: restDelegateOf(resource, useCases) });
    }
  }
  return servedByPath;
};

/** The use cases of CRUD and of the actions over the store, and after them the messages that the resource sends. */
const servedUseCasesOf = (
  resource: Resource,
  kept: Store,
  messaging: Messaging,
  hooksByName: ReadonlyMap<string, Hook>,
): Part => {
  const useCases = useCasesOf(resource, kept, hooksByName);
  return resource.send.size === 0 ? useCases : sendingOf(resource, useCases, messaging);
};

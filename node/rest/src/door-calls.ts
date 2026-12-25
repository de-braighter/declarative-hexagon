import { callOf, isList, type JsonObject, Operations } from "@de-braighter/hexagon-core";
import { invalidPropertyProblemOf, onlyTagsOf, type Person } from "@de-braighter/hexagon-flow";
import { accessOf, allow } from "./access.ts";
import type { Calls, DoorCall, DoorOutcome, Offer } from "./door.ts";
import { type CallInput, invoke, type Outcome } from "./invoke.ts";
import type { Served, ServedPlace } from "./route.ts";
import type { SignIn } from "./sign-in.ts";

/** An offer with the resource that serves it. */
interface Offered {
  readonly offer: Offer;
  readonly served: Served;
}

/**
 * What a door can do with the application, as Java's endpoint gives it: the offers of the resources in the order of
 * their paths, then those of the parts in the order of their places, and every call by the same way as over HTTP.
 */
export const callsOf = (
  served: ServedPlace,
  hiddenCalls: ReadonlySet<string>,
  signIn: SignIn | undefined,
): Calls => {
  const offered = offeredOf(served, "", hiddenCalls);
  const servedByOffer = new Map(offered.map((one) => [one.offer, one.served] as const));
  return {
    offers: offered.map((one) => one.offer),
    personOf: (request) => signIn?.agentOf?.(request),
    ...(signIn?.issuer === undefined ? {} : { issuer: signIn.issuer }),
    ...(signIn?.address === undefined ? {} : { address: signIn.address }),
    call: (offer, call, person) => callOfOffer(servedByOffer, offer, call, person),
  };
};

const offeredOf = (
  served: ServedPlace,
  place: string,
  hiddenCalls: ReadonlySet<string>,
): readonly Offered[] => {
  const ownOf = (path: string): readonly Offered[] => {
    const resource = served.servedByPath.get(path);
    return resource === undefined ? [] : offeredAt(resource, place + path, hiddenCalls);
  };
  const ofPart = (at: string): readonly Offered[] => {
    const part = served.partsByPlace.get(at);
    return part === undefined ? [] : offeredOf(part, place + at, hiddenCalls);
  };
  return [
    ...[...served.servedByPath.keys()].sort().flatMap(ownOf),
    ...[...served.partsByPlace.keys()].sort().flatMap(ofPart),
  ];
};

const offeredAt = (served: Served, path: string, hiddenCalls: ReadonlySet<string>): readonly Offered[] =>
  served.resource.operations
    .values()
    .filter((operation) => !hiddenCalls.has(callOf(path, operation)))
    .map((operation) => ({ offer: { path, resource: served.resource, operation }, served }));

const callOfOffer = async (
  servedByOffer: ReadonlyMap<Offer, Served>,
  offer: Offer,
  call: DoorCall,
  person: Person | undefined,
): Promise<DoorOutcome> => {
  const served = servedByOffer.get(offer);
  if (served === undefined) {
    throw new Error("This application does not offer it");
  }
  const route = { served, ...(call.id === undefined ? {} : { id: call.id }) };
  // Before anything is said about the call itself.
  allow(accessOf(route, offer.operation), person);
  if (offer.operation.isOnItem && (call.id === undefined || call.id === "")) {
    throw invalidPropertyProblemOf("id", "is required");
  }
  return doorOutcomeOf(offer, await invoke(route, offer.operation, inputOfCall(call), person));
};

/** The answer of a list as its items, any other as its item, with the count and the version where there are any. */
const doorOutcomeOf = (offer: Offer, outcome: Outcome): DoorOutcome => {
  const answer = outcome.answer;
  const answered = answer === undefined ? {} : { item: answer };
  return {
    ...(offer.operation.name === Operations.list.name ? { items: isList(answer) ? answer : [] } : answered),
    ...(outcome.total === undefined ? {} : { total: outcome.total }),
    ...(outcome.revision === undefined ? {} : { version: outcome.revision }),
  };
};

const inputOfCall = (call: DoorCall): CallInput => ({
  isGiven: call.input !== undefined,
  read: (): JsonObject => call.input ?? {},
  expectedTags: () => (call.version === undefined ? undefined : onlyTagsOf(call.version)),
});

import {
  callOf,
  callsOfResource,
  type Operation,
  Operations,
  type Resource,
} from "@de-braighter/hexagon-core";
import type { DocumentForm } from "../document-form.ts";
import type { Person } from "../person.ts";
import { Problem } from "../problem.ts";
import { HttpStatus } from "../status.ts";
import { checkMayCall, mayCall } from "./access.ts";
import { type CallInput, invoke, type Outcome } from "./invoke.ts";
import { isAtOrBelow, operationsOfRoute, routeOf, type Served, type ServedPlace } from "./route.ts";
import { unseenBy, withoutUnseen } from "./seen.ts";

/** One operation that the application offers to the outside, at the path the outside knows, a part's place included. */
export interface Offer {
  readonly path: string;
  readonly resource: Resource;
  readonly operation: Operation;
  /** The forms beside JSON in which a caller may ask for the answer; only the reading of one item has some. */
  readonly documents: readonly DocumentForm[];
}

/** What the outside finds at a path: the offers there, whatever the method, and the id of the item if the path names one. */
export interface FoundOffers {
  readonly offers: readonly Offer[];
  readonly id?: string;
}

/**
 * The one entrance of an application from outside, whether it is one file or made of parts, and whichever protocol a
 * caller speaks. What the application hides, where its parts stand and who may call what is decided here alone, so
 * REST, the page and the door of agents cannot differ in it. Who a caller is, the adapter asks the sign-in, since that
 * depends on the protocol. A message goes past the gate to the use cases, so it also reaches a call that is hidden.
 */
export interface Gate {
  /** Every offer, in the order of the paths, those of the parts after the own ones; what is hidden is not among them. */
  readonly offers: readonly Offer[];
  /** Throws the Problem 404 for a path that nobody has, and for one where everything is hidden. */
  readonly offersAt: (path: string) => FoundOffers;
  /** What the person may call, by the path of each resource in order, also of one where that is nothing. */
  readonly allowedByPath: (person: Person | undefined) => ReadonlyMap<string, readonly Operation[]>;
  /** The properties that the person does not see, by the path of each resource that has some. */
  readonly unseenByPath: (person: Person | undefined) => ReadonlyMap<string, readonly string[]>;
  /** Does one call for a person, or throws the Problem that a role, the contract, the state or a rule raises. */
  readonly call: (offer: Offer, input: CallInput, person: Person | undefined) => Promise<Outcome>;
}

/** A resource with the path under which the outside reaches it. */
interface Placed {
  readonly path: string;
  readonly served: Served;
}

/** @param hiddenCalls the calls, such as GET /library/members, that exist inside and answer as a path nobody has */
export const gateOf = (whole: ServedPlace, hiddenCalls: ReadonlySet<string> = new Set()): Gate => {
  const placed = placedOf(whole, "");
  const offersByCall = new Map<string, Offer>();
  const servedByOffer = new Map<Offer, Served>();
  for (const { path, served } of placed) {
    for (const operation of callsOfResource(served.resource)) {
      const call = callOf(path, operation);
      if (!hiddenCalls.has(call)) {
        const offer = {
          path,
          resource: served.resource,
          operation,
          documents: documentsOf(served, operation),
        };
        offersByCall.set(call, offer);
        servedByOffer.set(offer, served);
      }
    }
  }
  const offers = [...servedByOffer.keys()];
  return {
    offers,
    offersAt: (path) => offersAt(whole, "", path, offersByCall),
    allowedByPath: (person) => allowedByPathOf(placed, offers, person),
    unseenByPath: (person) =>
      new Map(
        placed
          .map(({ path, served }) => [path, unseenBy(served.resource, person)] as const)
          .filter(([, unseen]) => unseen.length > 0),
      ),
    call: async (offer, input, person) => {
      const served = servedByOffer.get(offer);
      if (served === undefined) {
        throw new Error("This application does not offer it");
      }
      // First who, then what: nobody hears anything about an item or an input that is not theirs to change.
      checkMayCall(offer, person);
      input.check();
      const outcome = await invoke(served, offer.operation, input, person);
      const { answer } = outcome;
      return answer === undefined
        ? outcome
        : { ...outcome, answer: withoutUnseen(answer, unseenBy(served.resource, person)) };
    },
  };
};

const documentsOf = (served: Served, operation: Operation): readonly DocumentForm[] =>
  operation.name === Operations.read.name ? (served.documents ?? []) : [];

const placedOf = (served: ServedPlace, place: string): readonly Placed[] => [
  ...[...served.servedByPath].sort(byName).map(([path, one]) => ({ path: place + path, served: one })),
  ...[...served.partsByPlace].sort(byName).flatMap(([at, part]) => placedOf(part, place + at)),
];

const byName = ([one]: readonly [string, unknown], [other]: readonly [string, unknown]): number =>
  Number(one > other) - Number(one < other);

/** The offers of the part whose place the path lies in, or else of the resources of this place. */
const offersAt = (
  served: ServedPlace,
  place: string,
  path: string,
  offersByCall: ReadonlyMap<string, Offer>,
): FoundOffers => {
  for (const [at, part] of served.partsByPlace) {
    if (isAtOrBelow(path, at)) {
      const inside = path.length === at.length ? "/" : path.slice(at.length);
      return offersAt(part, place + at, inside, offersByCall);
    }
  }
  const route = routeOf(served.servedByPath, path, place);
  const offers = operationsOfRoute(route).flatMap(
    (operation) => offersByCall.get(callOf(place + route.served.resource.path, operation)) ?? [],
  );
  const hasNone = offers.length === 0 && operationsOfRoute(route).length > 0;
  if (hasNone) {
    // A hidden call is not there for the outside, so it answers like a path nobody has.
    throw new Problem(HttpStatus.notFound, `No resource at ${place}${path}`);
  }
  return { offers, ...(route.id === undefined ? {} : { id: route.id }) };
};

const allowedByPathOf = (
  placed: readonly Placed[],
  offers: readonly Offer[],
  person: Person | undefined,
): ReadonlyMap<string, readonly Operation[]> => {
  const paths = placed.map(({ path }) => path).sort();
  const allowed = offers.filter((offer) => mayCall(offer, person));
  return new Map(
    paths.map((path) => [
      path,
      allowed.filter((offer) => offer.path === path).map((offer) => offer.operation),
    ]),
  );
};

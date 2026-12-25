import type { Json, JsonObject, Operation, Resource } from "@de-braighter/hexagon-core";
import type { Person } from "@de-braighter/hexagon-flow";
import type { Answer, Request } from "./request.ts";

/** One operation that the application offers to the outside, at the path the outside knows, a part's place included. */
export interface Offer {
  readonly path: string;
  readonly resource: Resource;
  readonly operation: Operation;
}

/** What comes of a call through a door: an item, or a page of a list with its count, and the version of a read item. */
export interface DoorOutcome {
  readonly item?: Json;
  readonly items?: readonly Json[];
  readonly total?: number;
  readonly version?: string;
}

/** What a door gives of one call: the id of an item, the input, and the version the caller has seen, each if any. */
export interface DoorCall {
  readonly id?: string;
  readonly input?: JsonObject;
  readonly version?: string;
}

/**
 * The application as a door sees it, as Java's Door.Calls: what it offers, who acts, and the calls themselves. What
 * a door lets somebody do goes through here and nowhere else, so the contract, the roles and the rules hold there too.
 */
export interface Calls {
  /** Every offer, always in the same order; what the application hides is not among them. */
  readonly offers: readonly Offer[];
  /** In whose name a program sends the request, by the header Authorization alone; a wrong one is thrown as a 401. */
  readonly personOf: (request: Request) => Person | undefined | Promise<Person | undefined>;
  /** The provider that gives a program the token of a person, where there is one. */
  readonly issuer?: string;
  /** Where the outside reaches the application, where it is known. */
  readonly address?: string;
  /** Does one call for a person, or throws the Problem that the contract, a role, the state or a rule raises. */
  readonly call: (offer: Offer, call: DoorCall, person: Person | undefined) => Promise<DoorOutcome>;
}

/** Another way into the application, beside HTTP for programs and the page for people, which speaks its own protocol. */
export interface Door {
  /** The paths at which this door stands, which no resource, part or page may have. */
  readonly paths: ReadonlySet<string>;
  readonly answerOf: (request: Request, calls: Calls) => Promise<Answer>;
}

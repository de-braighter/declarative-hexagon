import { isList, isTogether, type JsonObject, Operations } from "@de-braighter/hexagon-core";
import {
  type CallInput,
  type Gate,
  invalidPropertyProblemOf,
  type Offer,
  type Outcome,
  onlyTagsOf,
} from "@de-braighter/hexagon-flow";
import type { Calls, DoorCall, DoorOutcome } from "./door.ts";
import type { SignIn } from "./sign-in.ts";

/** What a door can do with the application, as Java's endpoint gives it: every call by the same gate as over HTTP. */
export const callsOf = (gate: Gate, signIn: SignIn | undefined): Calls => ({
  // A tool does an action with one item, so the calls with several are not among them.
  offers: gate.offers.filter(({ operation }) => !isTogether(operation)),
  personOf: (request) => signIn?.agentOf?.(request),
  ...(signIn?.issuer === undefined ? {} : { issuer: signIn.issuer }),
  ...(signIn?.address === undefined ? {} : { address: signIn.address }),
  call: async (offer, call, person) =>
    doorOutcomeOf(offer, await gate.call(offer, inputOf(offer, call), person)),
});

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

const inputOf = (offer: Offer, call: DoorCall): CallInput => ({
  ...(call.id === undefined ? {} : { id: call.id }),
  check: () => {
    if (offer.operation.isOnItem && (call.id === undefined || call.id === "")) {
      throw invalidPropertyProblemOf("id", "is required");
    }
  },
  isGiven: call.input !== undefined,
  read: (): JsonObject => call.input ?? {},
  expectedTags: () => (call.version === undefined ? undefined : onlyTagsOf(call.version)),
});

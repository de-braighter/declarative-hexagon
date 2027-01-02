import type { JsonObject, Operation } from "@de-braighter/hexagon-core";
import type { Approval } from "./approval.ts";
import type { Asked } from "./asked.ts";
import type { Page, Query } from "./page.ts";
import type { Person } from "./person.ts";
import type { Snapshot } from "./store.ts";
import type { Tags } from "./tags.ts";
import type { ConditionalRequest } from "./use-case-port.ts";

/**
 * One call of one operation inside the use cases, which its hooks read and change: a hook sees the input, and
 * after the work the output. It stays inside. The ports before and behind the use cases take and answer values.
 */
export interface Call<Input, Output> {
  readonly operation: Operation;
  input: Input;
  /** Absent on the way in, and on the way back if there is nothing to answer. */
  output?: Output;
  /** The versions of the item that the caller accepts. The write succeeds only if one of them is still stored. */
  expected?: Tags;
  /** The revision of the item that was read, if the store keeps one. */
  revision?: string;
  /** What the caller gives to an action besides the id, if the contract lets it give anything. */
  arguments?: JsonObject;
  /** What a use case has read and builds on, by property; null where it had no value. A store writes only if all of it is still stored. */
  unchanged?: JsonObject;
  /** Who acts; absent if nobody is signed in. A call that a call makes inside carries the same person. */
  person?: Person;
  /** The properties that whoever calls does not see; absent if there are none. */
  unseen?: readonly string[];
  /** What the rules and the write build on: the stored item with its revision, where the resource needs both. */
  stored?: Snapshot;
  /** What the rules have approved of this write; absent until a use case or a rule has looked at it. */
  approval?: Approval;
  /** What the rules were told of other items. The write takes place only if they would be told the same again. */
  asked?: readonly Asked[];
  /** The name of the action that makes this update, if it is one. */
  action?: string;
}

export const callOf = <Input, Output>(operation: Operation, input: Input): Call<Input, Output> => ({
  operation,
  input,
});

/** A call that another call makes inside, for the same person, as Java hands the person on. */
export const innerCallOf = <Input, Output>(
  operation: Operation,
  input: Input,
  outer: Call<unknown, unknown>,
): Call<Input, Output> => callForPersonOf(operation, input, outer.person);

/** A new call for the person who acts, or for nobody. */
const callForPersonOf = <Input, Output>(
  operation: Operation,
  input: Input,
  person: Person | undefined,
): Call<Input, Output> =>
  person === undefined ? callOf(operation, input) : { ...callOf<Input, Output>(operation, input), person };

/** The call that a request of the inbound port starts. */
export const callOfRequest = <Input, Output>(
  operation: Operation,
  input: Input,
  { person, expected, unseen }: ConditionalRequest,
): Call<Input, Output> => {
  const call = callForPersonOf<Input, Output>(operation, input, person);
  if (expected !== undefined) {
    call.expected = expected;
  }
  if (unseen !== undefined) {
    call.unseen = unseen;
  }
  return call;
};

/** What a call answers, as the hooks after its work have left it. */
export const outputOf = <Output>(call: Call<unknown, Output>): Output => {
  if (call.output === undefined) {
    throw new Error(`${call.operation.name}: a hook has taken the output away`);
  }
  return call.output;
};

/** A call of a list. */
export type ListCall = Call<Query, Page>;
/** A call that takes an item, such as a create or an update. */
export type ItemCall = Call<JsonObject, JsonObject>;
/** A call that takes the id of an item, such as a read or a delete. */
export type IdCall = Call<string, JsonObject>;

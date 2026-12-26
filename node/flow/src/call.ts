import type { JsonObject, Operation } from "@de-braighter/hexagon-core";
import type { Approval } from "./approval.ts";
import type { Snapshot } from "./part.ts";
import type { Person } from "./person.ts";
import type { Tags } from "./tags.ts";

/** The input of a list: the search parameters of the contract by name, typed as the contract declares them. */
export interface Query {
  readonly parameters: JsonObject;
}

/** The output of a list: one page of items, and how many items there are on all pages. */
export interface Page {
  readonly items: readonly JsonObject[];
  readonly total: number;
}

/**
 * One call of one operation on its way through the parts of a resource and back. Every part works on this same
 * structure: it reads the input and writes the output.
 */
export interface Call<Input, Output> {
  readonly operation: Operation;
  input: Input;
  /** Absent on the way in, and on the way back if there is nothing to answer. */
  output?: Output;
  /** The versions of the item that the caller accepts. A store writes only if it still holds one of them. */
  expected?: Tags;
  /** The revision of the item that was read, if the store keeps one. */
  revision?: string;
  /** What the caller gives to an action besides the id, if the contract lets it give anything. */
  arguments?: JsonObject;
  /** What a use case has read and builds on, by property; null where it had no value. A store writes only if all of it is still stored. */
  unchanged?: JsonObject;
  /** Who acts; absent if nobody is signed in. A call that a call makes inside carries the same person. */
  person?: Person;
  /** What the rules and the write build on: the stored item with its revision, where the resource needs both. */
  stored?: Snapshot;
  /** What the rules have approved of this write; absent until a use case or a rule has looked at it. */
  approval?: Approval;
  /** The checks of the item that this call is about to write, or for a delete of the item it removes, as Java's Call holds them. */
  checksBeforeWrite?: ((item: JsonObject) => void)[];
}

/**
 * Adds a check of the item that the call is about to write. A step after the write, such as sending a message,
 * checks there what it would refuse later, so that a refusal stores nothing.
 */
export const addCheckBeforeWrite = <Input, Output>(
  call: Call<Input, Output>,
  check: (item: JsonObject) => void,
): void => {
  call.checksBeforeWrite = [...(call.checksBeforeWrite ?? []), check];
};

/** Runs the checks that addCheckBeforeWrite added; a use case calls it with the item right before the store writes it. */
export const checkBeforeWrite = <Input, Output>(call: Call<Input, Output>, item: JsonObject): void => {
  for (const check of call.checksBeforeWrite ?? []) {
    check(item);
  }
};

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
export const callForPersonOf = <Input, Output>(
  operation: Operation,
  input: Input,
  person: Person | undefined,
): Call<Input, Output> =>
  person === undefined ? callOf(operation, input) : { ...callOf<Input, Output>(operation, input), person };

/** A call of a list. */
export type ListCall = Call<Query, Page>;
/** A call that takes an item, such as a create or an update. */
export type ItemCall = Call<JsonObject, JsonObject>;
/** A call that takes the id of an item, such as a read or a delete. */
export type IdCall = Call<string, JsonObject>;

import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  type Operation,
  type Resource,
  segmentOf,
  textAt,
} from "@de-braighter/hexagon-core";

/** What a refusal must say: its status, and if wanted the property it is about, and where the mistake lies in it. */
export interface ExpectedRefusal {
  readonly status: number;
  readonly property?: string;
  /** A JSON pointer such as /lines/1/quantity. */
  readonly at?: string;
}

/** One thing that somebody does, and what must come of it. */
export interface Step {
  /** Its place in the scenario, from 1. */
  readonly position: number;
  /** Who acts, or undefined for somebody who is not signed in. */
  readonly person?: string;
  readonly operation: Operation;
  readonly resource: Resource;
  /** The name of the item that the step is about; undefined for a new item and for a list. */
  readonly item?: string;
  /** What is entered. */
  readonly input: JsonObject;
  /** What the new item is called from now on. */
  readonly newName?: string;
  /** What the answer holds. */
  readonly expected?: Json;
  /** How the application says no; without it the step must succeed. */
  readonly refusal?: ExpectedRefusal;
}

/** The step as a person reads it, such as: step 2 (Sam: approve train). */
export const nameOfStep = ({ position, person, operation, item, resource }: Step): string =>
  `step ${position} (${person ?? "somebody"}: ${segmentOf(operation)} ${item ?? resource.path})`;

/** The text of a member, or undefined where the step does not say it. */
export const saidTextOf = (says: Json | undefined, name: string): string | undefined =>
  memberOf(says, name) === undefined ? undefined : textAt(says, name);

/** What the step says of a refusal: the status alone, or the status with a place. */
export const refusalOf = (says: JsonObject): ExpectedRefusal | undefined => {
  const refused = memberOf(says, "refused");
  if (!isObject(refused)) {
    return refused === undefined ? undefined : { status: Number(refused) };
  }
  const at = saidTextOf(refused, "at");
  return {
    status: Number(memberOf(refused, "status")),
    property: textAt(refused, "property"),
    ...(at === undefined ? {} : { at }),
  };
};

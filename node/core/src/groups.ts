import { type Json, memberOf, membersOf, textAt } from "./json.ts";
import type { Resource, Total } from "./resource.ts";

/** The part of a date that puts items into one group. */
export const Period = { year: "year", quarter: "quarter", month: "month" } as const;
export type Period = (typeof Period)[keyof typeof Period];

/** What the items of a group have in common: the value of a property, or the period of a date. */
export interface GroupKey {
  readonly property: string;
  readonly period?: Period;
}

/** What a weave file says of a resource whose items are groups. */
export interface GroupSpecification {
  readonly of: string;
  readonly where?: Json;
  readonly by: ReadonlyMap<string, GroupKey>;
  /** What each total adds up or counts: `{ sum: amount }` or `{ count: true }`. */
  readonly totals: ReadonlyMap<string, Json>;
}

/** The items of a resource that nobody writes: each is a group of the items of another one, made at each read. */
export interface Groups {
  readonly of: string;
  readonly by: ReadonlyMap<string, GroupKey>;
  /** At least one, and all of them ask with the same conditions. */
  readonly totals: ReadonlyMap<string, Total>;
}

export const groupSpecificationOf = (value: Json): GroupSpecification => {
  const where = memberOf(value, "where");
  return {
    of: textAt(value, "of"),
    ...(where === undefined ? {} : { where }),
    by: new Map(membersOf(memberOf(value, "by")).map(([name, key]) => [name, keyOf(key)])),
    totals: new Map(membersOf(memberOf(value, "totals"))),
  };
};

const keyOf = (value: Json): GroupKey => {
  const period = Object.values(Period).find((one) => memberOf(value, one) !== undefined);
  return period === undefined ? { property: String(value) } : { property: textAt(value, period), period };
};

/** As the model writes a key: `issued`, or `month of issued`. */
export const keyTextOf = ({ property, period }: GroupKey): string =>
  period === undefined ? property : `${period} of ${property}`;

/** Whether the items of the resource are groups, so that no table holds any. */
export const isGrouped = ({ groups }: Resource): boolean => groups !== undefined;

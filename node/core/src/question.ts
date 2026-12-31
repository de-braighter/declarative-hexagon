import type { ItemReference } from "./item-references.ts";
import type { JsonObject } from "./json.ts";

/** How a condition compares a property of another item with the value that a rule gives. */
export const Comparison = {
  is: "is",
  below: "below",
  above: "above",
  atMost: "atMost",
  atLeast: "atLeast",
} as const;
export type Comparison = (typeof Comparison)[keyof typeof Comparison];

/** What a question asks for: one value of the item that a reference names, or the sum or the count of all that fit. */
export const Measure = { value: "value", sum: "sum", count: "count" } as const;
export type Measure = (typeof Measure)[keyof typeof Measure];

export interface QuestionCondition {
  readonly property: string;
  readonly comparison: Comparison;
  /** The object that holds the value to compare with, so that a decimal keeps all its digits. */
  readonly holder: JsonObject;
  readonly key: string;
}

/** What a rule wants to know of the items of a resource, with the values of one call. */
export interface Question {
  /** The path of the resource whose items are asked. */
  readonly of: string;
  readonly measure: Measure;
  /** The property whose value or sum is asked; a count has none. */
  readonly property?: string;
  /** Items that fit all of them count. An empty value fits none. */
  readonly conditions: readonly QuestionCondition[];
  /** The id of the item of the call itself, which never counts. */
  readonly except?: string;
  /** The reference that names the item, where one value is asked. */
  readonly reference?: ItemReference;
}

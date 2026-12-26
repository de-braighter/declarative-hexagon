import type { JsonObject } from "@de-braighter/hexagon-core";

/** What a list asks for: the search parameters of the contract by name, typed as the contract declares them. */
export interface Query {
  readonly parameters: JsonObject;
}

/** What a list answers: one page of items, and how many items there are on all pages. */
export interface Page {
  readonly items: readonly JsonObject[];
  readonly total: number;
}

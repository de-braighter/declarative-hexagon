import type { JsonObject } from "@de-braighter/hexagon-core";

/** The property that says whose an item is, and the id of the person that it has to hold. */
export interface Owner {
  readonly property: string;
  readonly id: string;
}

/** What a list asks for: the search parameters of the contract by name, typed as the contract declares them. */
export interface Query {
  readonly parameters: JsonObject;
  /** Whose items alone the list answers; without it those of everybody. */
  readonly owner?: Owner;
  /** The properties in which a search for a text does not look. */
  readonly unseen?: readonly string[];
}

/** What a list answers: one page of items, and how many items there are on all pages. */
export interface Page {
  readonly items: readonly JsonObject[];
  readonly total: number;
}

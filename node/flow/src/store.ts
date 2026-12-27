import type { JsonObject } from "@de-braighter/hexagon-core";
import type { Page, Query } from "./page.ts";
import type { Tags } from "./tags.ts";

/** An item as a store reads it, with its revision where the store keeps one. */
export interface StoredItem {
  readonly item: JsonObject;
  readonly revision?: string | undefined;
}

/** What a store keeps of one item beyond its values: the revision, which changes with every write. */
export interface Snapshot {
  readonly item: JsonObject;
  readonly revision: string;
}

/** What must still be stored for an update to write. All of it is judged in the same step as the write. */
export interface UpdateCondition {
  /** The versions of the item that the caller accepts. */
  readonly expected?: Tags | undefined;
  /** The revision of the item that the rules have read. */
  readonly revision?: string | undefined;
  /** What a use case has read and builds on, by property; null where it had no value. */
  readonly unchanged?: JsonObject | undefined;
}

/** The driven port that keeps the items of one resource. It knows neither persons, nor actions, nor hooks. */
export interface Store {
  list(query: Query): Promise<Page>;
  /** Answers the item as it is stored. */
  create(item: JsonObject): Promise<JsonObject>;
  read(id: string): Promise<StoredItem | undefined>;
  /**
   * Replaces the item of the same id and answers it as it is stored, or nothing if there is none. It ends with a
   * problem if the item is not as the condition says.
   */
  update(item: JsonObject, condition: UpdateCondition): Promise<JsonObject | undefined>;
  /** Removes the item, and ends with a problem if it is at none of the expected versions. */
  delete(id: string, expected?: Tags): Promise<void>;
  /** The item with its revision, which an ETag and a conditional write need. Only a store that keeps revisions has it. */
  snapshotOf(id: string): Promise<Snapshot | undefined>;
}

import type { JsonObject } from "@de-braighter/hexagon-core";
import type { Ask, Asked } from "./asked.ts";
import type { Page, Query } from "./page.ts";
import type { Person } from "./person.ts";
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
  /** The name of the action that makes the change, if it is one, for a history to tell. */
  readonly action?: string | undefined;
  /** What the rules were told of other items. */
  readonly asked?: readonly Asked[] | undefined;
}

/** Which items of a resource an action is due for. */
export interface DueQuestion {
  readonly state: string;
  readonly states: readonly string[];
  /** The property with the date, and the latest one with which an item is due. */
  readonly date: string;
  readonly latest: string;
  /** Only the items behind this id, in the order of the codes of its letters. */
  readonly behind: string;
  readonly limit: number;
}

/** The bytes of the file with this id, or undefined where it is gone. */
export type ContentOf = (id: string) => Promise<Uint8Array | undefined>;

/** The ids of the items that are due, in their order. */
export type FindDue = (question: DueQuestion) => Promise<readonly string[]>;

/**
 * The driven port that keeps the items of one resource. It knows neither actions nor hooks. Each function gets last
 * the person who acts, or undefined if nobody is signed in: a store in front of another system can act there for this
 * person. The use cases have judged the roles before, so a store that keeps the items itself needs no person.
 */
export interface Store {
  list(query: Query, person?: Person): Promise<Page>;
  /** Answers the item as it is stored. It ends with a problem if what the rules were told of other items has changed. */
  create(item: JsonObject, person?: Person, asked?: readonly Asked[]): Promise<JsonObject>;
  read(id: string, person?: Person): Promise<StoredItem | undefined>;
  /**
   * Replaces the item of the same id and answers it as it is stored, or nothing if there is none. It ends with a
   * problem if the item is not as the condition says.
   */
  update(item: JsonObject, condition: UpdateCondition, person?: Person): Promise<JsonObject | undefined>;
  /** Removes the item, and ends with a problem if it is at none of the expected versions. */
  delete(id: string, expected?: Tags, person?: Person): Promise<void>;
  /** The item with its revision, which an ETag and a conditional write need. Only a store that keeps revisions has it. */
  snapshotOf(id: string, person?: Person): Promise<Snapshot | undefined>;
  /** Answers a question of a rule. Only a store that knows the other resources of its file has it. */
  ask?: Ask;
  /**
   * Stores every change that the work makes in this store, or none of them if it fails. Only a store that keeps the
   * items itself has it.
   */
  transact?<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  /** The content of a file. Only the store of a resource of files has it. */
  contentOf?: ContentOf;
  /** Finds what is due. Only a store that keeps the items itself has it. */
  findDue?: FindDue;
}

import type { JsonObject } from "@de-braighter/hexagon-core";
import type { IdCall, ItemCall, ListCall } from "./call.ts";

/**
 * One of the three parts of a resource: the driving adapter, the use case or the driven adapter. They share this
 * port, so each hands a call on to the next one. An operation a part does not offer is never called on it, since
 * the contract decides which operations a resource has.
 */
export interface Part {
  list(call: ListCall): Promise<void>;
  create(call: ItemCall): Promise<void>;
  /** The output is the item, or absent if there is none. */
  read(call: IdCall): Promise<void>;
  /** The input carries its id. The output is the item as it was updated, or absent if there is none. */
  update(call: ItemCall): Promise<void>;
  /** The output is the item that was deleted, if the part knows it. */
  delete(call: IdCall): Promise<void>;
  /** An action of the contract, named by the operation; offered only by a part of a resource with actions. */
  act?(call: IdCall): Promise<void>;
}

/** What a store keeps of one item beyond its values: the revision, which changes with every write. */
export interface Snapshot {
  readonly item: JsonObject;
  readonly revision: string;
}

/** A store that can tell the revision of an item, which an ETag and a conditional write need. */
export interface SnapshotReader {
  snapshotOf(id: string): Promise<Snapshot | undefined>;
}

/** A driven part that keeps the items. */
export type Store = Part & SnapshotReader;

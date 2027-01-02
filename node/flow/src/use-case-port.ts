import type { JsonObject, Operation } from "@de-braighter/hexagon-core";
import type { Page, Query } from "./page.ts";
import type { Person } from "./person.ts";
import type { StoredItem } from "./store.ts";
import type { Tags } from "./tags.ts";

/** What every request says: who acts, or nobody where nobody is signed in. */
export interface Request {
  readonly person?: Person | undefined;
  /** The properties that this caller does not see. An update keeps them, and a search does not look at them. */
  readonly unseen?: readonly string[];
}

/** What a request on an item says beside it: the versions of the item that the caller accepts, or none if any will do. */
export interface ConditionalRequest extends Request {
  readonly expected?: Tags | undefined;
}

export interface ListRequest extends Request, Query {}

export interface CreateRequest extends Request {
  readonly item: JsonObject;
}

export interface ReadRequest extends Request {
  readonly id: string;
}

export interface UpdateRequest extends ConditionalRequest {
  /** The item that replaces the stored one of its id. */
  readonly item: JsonObject;
}

export interface DeleteRequest extends ConditionalRequest {
  readonly id: string;
}

export interface ActRequest extends ConditionalRequest {
  /** The action of the contract. */
  readonly operation: Operation;
  readonly id: string;
  /** What the caller gives besides the id, if the contract lets it give anything. */
  readonly input?: JsonObject | undefined;
}

export interface ActTogetherRequest extends Request {
  /** The action with several items. */
  readonly operation: Operation;
  /** The ids of the items, and what the action takes. */
  readonly input: JsonObject;
}

/**
 * The inbound port of a resource: what its driving adapters, HTTP and messages alike, may ask of it. Each request
 * says all that the use case needs, and each answer is what it returns. A problem ends a request that it refuses. An
 * operation that the contract does not offer is never asked.
 */
export interface UseCases {
  list(request: ListRequest): Promise<Page>;
  /** Answers the item as it was created. */
  create(request: CreateRequest): Promise<JsonObject>;
  /** Answers the item, with its revision where the store keeps one. */
  read(request: ReadRequest): Promise<StoredItem>;
  /** Answers the item as it was updated. */
  update(request: UpdateRequest): Promise<JsonObject>;
  /** Answers the item that is gone. */
  delete(request: DeleteRequest): Promise<JsonObject>;
  /** Answers the item after the action; offered only for a resource with actions. */
  act?(request: ActRequest): Promise<JsonObject>;
  /** Does an action with several items, or with none of them, and answers them in the same order. */
  actTogether?(request: ActTogetherRequest): Promise<readonly JsonObject[]>;
}

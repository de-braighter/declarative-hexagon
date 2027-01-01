/** What a part of the hexagon does for one call: a CRUD operation or an action on an item. */
export interface Operation {
  /** As in a hook point, such as Create or Approve. */
  readonly name: string;
  readonly method: HttpMethod;
  readonly isOnItem: boolean;
  /** The status of a successful answer. */
  readonly status: number;
  readonly isAction: boolean;
  /** Whether the call takes an item as its input, so that a request body belongs to it. */
  readonly takesItem: boolean;
}

/** The methods of HTTP that the operations use. */
export const HttpMethod = { get: "get", post: "post", put: "put", delete: "delete" } as const;
export type HttpMethod = (typeof HttpMethod)[keyof typeof HttpMethod];

const OK = 200;
const CREATED = 201;
const NO_CONTENT = 204;

const crud = (
  name: string,
  method: HttpMethod,
  isOnItem: boolean,
  status: number,
  takesItem: boolean,
): Operation => ({
  name,
  method,
  isOnItem,
  status,
  isAction: false,
  takesItem,
});

export const Operations = {
  list: crud("List", HttpMethod.get, false, OK, false),
  create: crud("Create", HttpMethod.post, false, CREATED, true),
  read: crud("Read", HttpMethod.get, true, OK, false),
  update: crud("Update", HttpMethod.put, true, OK, true),
  delete: crud("Delete", HttpMethod.delete, true, NO_CONTENT, false),
} as const;

const CRUD: readonly Operation[] = Object.values(Operations);

/** Whether the name, such as Create, is the name of an operation of CRUD. */
export const isCrud = (name: string): boolean => CRUD.some((operation) => operation.name === name);

/** The name with its first letter in capitals, such as Approve of approve. */
export const withCapitalOf = (name: string): string => name.charAt(0).toUpperCase() + name.slice(1);

/** An action on an existing item, such as approve; in a contract it is POST /things/{id}/approve. */
export const actionNamed = (name: string): Operation => ({
  name: withCapitalOf(name),
  method: HttpMethod.post,
  isOnItem: true,
  status: OK,
  isAction: true,
  takesItem: false,
});

/** Whether the call does an action with several items, such as POST /things/approve. */
export const isTogether = (operation: Operation): boolean => operation.isAction && !operation.isOnItem;

/** The operation with this name as it appears in a hook point or the weave file, such as Create or approve. */
export const operationNamed = (name: string): Operation =>
  CRUD.find((operation) => operation.name === withCapitalOf(name)) ?? actionNamed(name);

/** The CRUD operation of a method on the collection or on an item, if there is one. */
export const crudOperationOf = (method: string, isOnItem: boolean): Operation | undefined =>
  CRUD.find((operation) => operation.method === method && operation.isOnItem === isOnItem);

/** The name as it appears in a path and in the weave file, such as approve. */
export const segmentOf = (operation: Operation): string =>
  operation.name.charAt(0).toLowerCase() + operation.name.slice(1);

/** The usual order: list, create, read, update, delete, then the actions by name. */
export const compareOperations = (first: Operation, second: Operation): number => {
  const order = ordinalOf(first) - ordinalOf(second);
  if (order !== 0) {
    return order;
  }
  if (first.name === second.name) {
    return 0;
  }
  return first.name < second.name ? -1 : 1;
};

const ordinalOf = (operation: Operation): number =>
  operation.isAction ? CRUD.length : CRUD.findIndex((known) => known.name === operation.name);

/** A set of operations that keeps the usual order; operations are the same when their names are. */
export class OperationSet {
  private readonly byName = new Map<string, Operation>();

  add(operation: Operation): void {
    this.byName.set(operation.name, operation);
  }

  has(operation: Operation): boolean {
    return this.byName.has(operation.name);
  }

  delete(operation: Operation): void {
    this.byName.delete(operation.name);
  }

  get size(): number {
    return this.byName.size;
  }

  values(): readonly Operation[] {
    return [...this.byName.values()].sort(compareOperations);
  }
}

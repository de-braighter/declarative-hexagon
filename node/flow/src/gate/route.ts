import { type Operation, type Resource, segmentOf, togethersOf } from "@de-braighter/hexagon-core";
import type { DocumentForm } from "../document-form.ts";
import { Problem } from "../problem.ts";
import { HttpStatus } from "../status.ts";
import type { UseCases } from "../use-case-port.ts";

/** A resource as the gate serves it: what the contract says, and the driving adapter that takes its calls. */
export interface Served {
  readonly resource: Resource;
  readonly adapter: UseCases;
  /** The forms beside JSON in which the outside may ask for one item; absent where there are none. */
  readonly documents?: readonly DocumentForm[];
}

/**
 * What an application serves at one place: its own resources by path, and the applications it is made of by the
 * place they stand at. A part sees the paths of its own contract and does not know where it was put.
 */
export interface ServedPlace {
  readonly servedByPath: ReadonlyMap<string, Served>;
  readonly partsByPlace: ReadonlyMap<string, ServedPlace>;
}

/** Where a request leads: the resource, the id of an item if it names one, and the action if it calls one. */
export interface Route {
  readonly served: Served;
  /** The action with several items, if the path could also name one. An item whose id reads like it stays reachable. */
  readonly together?: Operation;
  readonly id?: string;
  readonly action?: string;
}

/**
 * The route of a path: /things, /things/{id}, /things/action or /things/{id}/action, as the Java build finds it. A path that leads
 * to no resource, or to an action the resource does not have, answers 404.
 * @param place the path under which the application is reached as a part of another one, or empty
 */
export const routeOf = (servedByPath: ReadonlyMap<string, Served>, path: string, place: string): Route => {
  const route =
    collectionRouteOf(servedByPath, path) ??
    itemRouteOf(servedByPath, path) ??
    actionRouteOf(servedByPath, path);
  const action = route?.action;
  if (route === undefined || (action !== undefined && !hasAction(route.served.resource, action))) {
    throw new Problem(HttpStatus.notFound, `No resource at ${place}${path}`);
  }
  return route;
};

const collectionRouteOf = (servedByPath: ReadonlyMap<string, Served>, path: string): Route | undefined => {
  const served = servedByPath.get(path);
  return served === undefined ? undefined : { served };
};

const itemRouteOf = (servedByPath: ReadonlyMap<string, Served>, path: string): Route | undefined => {
  const id = lastOf(path);
  const served = id === "" ? undefined : servedByPath.get(parentOf(path));
  if (served === undefined) {
    return undefined;
  }
  const together = togethersOf(served.resource).find(({ operation }) => segmentOf(operation) === id);
  return { served, id, ...(together === undefined ? {} : { together: together.operation }) };
};

const actionRouteOf = (servedByPath: ReadonlyMap<string, Served>, path: string): Route | undefined => {
  const collection = parentOf(parentOf(path));
  if (collection === "") {
    return undefined;
  }
  const action = lastOf(path);
  const id = lastOf(parentOf(path));
  const served = action === "" || id === "" ? undefined : servedByPath.get(collection);
  return served === undefined ? undefined : { served, id, action };
};

const hasAction = (resource: Resource, action: string): boolean =>
  resource.operations.values().some((operation) => operation.isAction && segmentOf(operation) === action);

/** The operations that a route offers, whatever the method. */
export const operationsOfRoute = (route: Route): readonly Operation[] => [
  ...route.served.resource.operations
    .values()
    .filter((operation) =>
      route.action === undefined
        ? !operation.isAction && operation.isOnItem === (route.id !== undefined)
        : operation.isAction && segmentOf(operation) === route.action,
    ),
  ...(route.together === undefined ? [] : [route.together]),
];

export const lastOf = (path: string): string => path.slice(path.lastIndexOf("/") + 1);

/** Whether a path is a place itself or lies below it, as a part, a sign-in or a page takes the paths below it. */
export const isAtOrBelow = (path: string, place: string): boolean =>
  path === place || path.startsWith(`${place}/`);

export const parentOf = (path: string): string => path.slice(0, Math.max(0, path.lastIndexOf("/")));

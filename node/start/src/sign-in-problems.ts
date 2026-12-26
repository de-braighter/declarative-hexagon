import { EVERYBODY, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { isAtOrBelow } from "@de-braighter/hexagon-rest";
import { httpPathsOf, pathsBesideOf, placesOf } from "./paths.ts";

/** An operation for a person in a file of an application that knows nobody, in Java's words. */
export const personProblemsOf = (application: ReadApplication, hasSignIn: boolean): readonly string[] =>
  hasSignIn ? [] : [...application.declarations.resources.values()].flatMap(nobodyProblemsOf);

/**
 * What stands beside the whole application answers before a resource or a part does, so it needs paths of its own:
 * a path of a door or of the sign-in that a page or a resource takes, and a part whose place takes a path that the
 * application serves itself, in Java's words and order.
 * @param signInPaths the paths of the sign-in, or undefined without one
 * @param pagePaths the paths of the files of the pages
 * @param doorPaths the paths of the other doors, judged before the sign-in's, as in Java
 */
export const pathProblemsOf = (
  application: ReadApplication,
  signInPaths: ReadonlySet<string> | undefined,
  pagePaths: readonly string[],
  doorPaths: readonly string[] = [],
): readonly string[] => {
  const resourcePaths = [...httpPathsOf(application.declarations), ...pathsBesideOf(application)];
  // Java's set of the paths has no order of its own, so both builds name them sorted.
  const paths = [...(signInPaths ?? [])].sort();
  const isTaken = (path: string): boolean =>
    pagePaths.includes(path) || resourcePaths.some((resourcePath) => isAtOrBelow(path, resourcePath));
  const doors = [...doorPaths].sort();
  const takenByDoors = doors
    .filter(isTaken)
    .map((path) => `${path}: the path belongs to another door of the application`);
  const taken = paths.filter(isTaken).map((path) => `${path}: the path belongs to the sign-in`);
  const beside = [...new Set([...pagePaths, ...doors, ...paths])].sort();
  const placedAt = (place: string): readonly string[] =>
    beside
      .filter((path) => isAtOrBelow(path, place))
      .map((path) => `${place}: the application serves ${path} itself, so no part can have this place`);
  return [...takenByDoors, ...taken, ...placesOf(application).flatMap(placedAt)];
};

const nobodyProblemsOf = (resource: Resource): readonly string[] => {
  const closed = resource.operations
    .values()
    .filter((operation) => !(resource.accesses.get(operation.name) ?? EVERYBODY).isOpen)
    .map((operation) => operation.name);
  return closed.length === 0
    ? []
    : [
        `${resource.path}: the contract asks for a person, but the application has no sign-in, see [${closed.join(", ")}]`,
      ];
};

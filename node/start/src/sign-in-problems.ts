import { EVERYBODY, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { isAtOrBelow } from "@de-braighter/hexagon-rest";

/**
 * What only the place where an application runs can get wrong, in Java's words and order: an operation for a person
 * where the file knows nobody, a path of the sign-in that a page or a resource takes, and a part whose place takes a
 * path that the application serves itself, a page or one of the sign-in. A part has no sign-in or pages of its own,
 * as in Java.
 * @param signInPaths the paths of the sign-in of the whole application, or undefined for a part or without one
 * @param pagePaths the paths of the files of the pages of the whole application
 * @param doorPaths the paths of the other doors of the whole application, judged before the sign-in's, as in Java
 */
export const fitProblemsOf = (
  application: ReadApplication,
  signInPaths: ReadonlySet<string> | undefined,
  pagePaths: readonly string[],
  doorPaths: readonly string[] = [],
): readonly string[] => {
  const resources = [...application.declarations.resources.values()];
  const nobody = signInPaths === undefined ? resources.flatMap(nobodyProblemsOf) : [];
  // Java's set of the paths has no order of its own, so both builds name them sorted.
  const paths = [...(signInPaths ?? [])].sort();
  const isTaken = (path: string): boolean =>
    pagePaths.includes(path) ||
    resources.some((resource) => resource.http && isAtOrBelow(path, resource.path));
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
  return [...nobody, ...takenByDoors, ...taken, ...placesOf(application).flatMap(placedAt)];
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

/** Where the parts stand, sorted; the parts of a part without a place of its own stand beside it, as in Java. */
const placesOf = (application: ReadApplication): readonly string[] =>
  [
    ...new Set(
      [...application.parts].flatMap(([name, part]) => {
        const at = application.declarations.parts.get(name)?.at;
        return at === undefined ? placesOf(part) : [at];
      }),
    ),
  ].sort();

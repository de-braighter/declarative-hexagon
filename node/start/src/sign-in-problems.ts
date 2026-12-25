import { EVERYBODY, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";

/**
 * The problems of one file with the sign-in, in Java's words and order: an operation for a person where the file
 * knows nobody, a resource on a path of the sign-in, and a part whose place takes one. A part has no sign-in of its
 * own, as in Java.
 * @param signInPaths the paths of the sign-in of the whole application, or undefined for a part or without one
 */
export const signInProblemsOf = (
  application: ReadApplication,
  signInPaths: ReadonlySet<string> | undefined,
): readonly string[] => {
  const resources = [...application.declarations.resources.values()];
  if (signInPaths === undefined) {
    return resources.flatMap(nobodyProblemsOf);
  }
  // Java's set of the paths has no order of its own, so both builds name them sorted.
  const paths = [...signInPaths].sort();
  const taken = paths
    .filter((path) => resources.some((resource) => resource.http && isAtOrBelow(path, resource.path)))
    .map((path) => `${path}: the path belongs to the sign-in`);
  const placed = placesOf(application).flatMap((place) =>
    paths
      .filter((path) => isAtOrBelow(path, place))
      .map((path) => `${place}: the application serves ${path} itself, so no part can have this place`),
  );
  return [...taken, ...placed];
};

const isAtOrBelow = (path: string, place: string): boolean => path === place || path.startsWith(`${place}/`);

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

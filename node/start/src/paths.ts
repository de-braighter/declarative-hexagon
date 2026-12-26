import type { Declarations, ReadApplication } from "@de-braighter/hexagon-core";

/** The paths of the resources that a file offers over HTTP. */
export const httpPathsOf = (declarations: Declarations): readonly string[] =>
  [...declarations.resources.values()].filter((resource) => resource.http).map((resource) => resource.path);

/** The paths of the parts without a place of their own, which stand beside those of the file itself, sorted. */
export const pathsBesideOf = (application: ReadApplication): readonly string[] =>
  sortedOf(
    [...application.parts].flatMap(([name, part]) =>
      placeOf(application, name) === undefined
        ? [...httpPathsOf(part.declarations), ...pathsBesideOf(part)]
        : [],
    ),
  );

/** Where the parts stand, sorted; the parts of a part without a place of its own stand beside it, as in Java. */
export const placesOf = (application: ReadApplication): readonly string[] =>
  sortedOf(
    [...application.parts].flatMap(([name, part]) => {
      const at = placeOf(application, name);
      return at === undefined ? placesOf(part) : [at];
    }),
  );

const placeOf = (application: ReadApplication, partName: string): string | undefined =>
  application.declarations.parts.get(partName)?.at;

const sortedOf = (paths: readonly string[]): readonly string[] => [...new Set(paths)].sort();

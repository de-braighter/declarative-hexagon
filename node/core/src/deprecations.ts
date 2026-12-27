import type { ReadApplication } from "./application.ts";
import { hookPointOf, Layer } from "./hook-point.ts";

/**
 * What works today and goes away: the hooks at the store, by the file and its parts, in the words of the Java build.
 * A store only keeps items, so a rule of the domain belongs into the use case.
 */
export const deprecationsOf = (application: ReadApplication): readonly string[] => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  const own = [...application.declarations.resources.values()].flatMap(({ path, hookNames }) =>
    [...hookNames.keys()]
      .filter((key) => hookPointOf(key)?.layer === Layer.driven)
      .sort()
      .map(
        (key) =>
          `${where}${path}: hook ${key} is deprecated, because a store only keeps items. Use a hook of the use case`,
      ),
  );
  return [...own, ...[...application.parts.values()].flatMap(deprecationsOf)];
};

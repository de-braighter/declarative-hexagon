import { isGrouped } from "./groups.ts";
import { DefaultPart, type Resource, tracksRevision } from "./resource.ts";

/** Every writer sharing a revision-protected table needs the same storage protocol. */
export const checkStoredRuleTables = (resources: ReadonlyMap<string, Resource>, problems: string[]): void => {
  const all = [...resources.values()].filter((resource) => !isGrouped(resource));
  const tables = new Set(all.filter(tracksRevision).map((resource) => resource.table));
  for (const table of tables) {
    const paths = all
      .filter((resource) => resource.parts.driven === DefaultPart.driven && resource.table === table)
      .map((resource) => resource.path);
    if (paths.length > 1) {
      problems.push(`Revision-protected table '${table}' is woven by [${paths.join(", ")}]`);
    }
  }
};

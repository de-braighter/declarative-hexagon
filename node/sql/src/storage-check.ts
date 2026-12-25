import type { Resource } from "@de-braighter/hexagon-core";
import { typeOf } from "@de-braighter/hexagon-core";
import { migrationProblemsOf } from "./migrations-check.ts";

/**
 * What the Java build's OwnTables refuses before it connects, in its words: two resources that share a table and
 * give one column two types. The Java build keeps the store in memory in tables too, so this holds for every store.
 */
export const columnTypeProblemsOf = (resources: readonly Resource[]): readonly string[] => {
  const typesByTable = new Map<string, Map<string, string>>();
  const problems: string[] = [];
  for (const resource of resources) {
    const types = typesByTable.get(resource.table) ?? new Map<string, string>();
    typesByTable.set(resource.table, types);
    for (const [property, schema] of resource.properties) {
      const column = resource.columns.get(property) ?? property;
      const type = typeOf(schema);
      const other = types.get(column);
      types.set(column, type);
      if (other !== undefined && other !== type) {
        problems.push(
          `${resource.path}: the column ${resource.table}.${column} has the type ${type} here and ${other} for another resource`,
        );
      }
    }
  }
  return problems;
};

/** What the Java build's Weaver refuses of a file of migrations that has nothing to run on. */
export const migrationStoreProblemsOf = (
  resources: readonly Resource[],
  migrations: string | undefined,
): readonly string[] =>
  migrations !== undefined && resources.length === 0 ? ["migrations need a store that can run them"] : [];

/** What the Java build's OwnTables.check refuses before it connects: the types of the columns, then the migrations. */
export const storageProblemsOf = (
  resources: readonly Resource[],
  migrations: string | undefined,
): readonly string[] => [...columnTypeProblemsOf(resources), ...migrationProblemsOf(migrations, resources)];

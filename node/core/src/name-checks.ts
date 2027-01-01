import type { ResourceReading } from "./resource-checks.ts";

const PLAIN_NAME = /^[A-Za-z_][A-Za-z0-9_]*$/;

/** Names cannot be bound as parameters of a statement, so only plain identifiers are accepted. */
export const checkNames = (
  reading: ResourceReading,
  table: string,
  columns: ReadonlyMap<string, string>,
): void => {
  for (const name of [table, ...columns.values()].filter((candidate) => !PLAIN_NAME.test(candidate))) {
    reading.problems.push(`${reading.path}: '${name}' is not a valid table or column name`);
  }
  if (new Set(columns.values()).size < columns.size) {
    reading.problems.push(`${reading.path}: two properties share a column`);
  }
};

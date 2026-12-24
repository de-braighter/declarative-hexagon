import type { JsonObject } from "@de-braighter/hexagon-core";
import { columnValueAt, isEqualInColumn } from "./column-order.ts";

/** Whether every property that a use case built on still holds what it read; one it read as null must still be empty. */
export const isUnchanged = (stored: JsonObject, unchanged: JsonObject): boolean =>
  Object.keys(unchanged).every((property) => isStillThere(stored, unchanged, property));

const isStillThere = (stored: JsonObject, unchanged: JsonObject, property: string): boolean => {
  const read = columnValueAt(unchanged, property);
  const now = columnValueAt(stored, property);
  return read.value === null ? now.value === null : isEqualInColumn(now, read);
};

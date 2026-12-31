import { isSameJson, type Json, type JsonObject } from "@de-braighter/hexagon-core";
import { columnValueAt, isEqualInColumn } from "./column-order.ts";

/** Whether every property that a use case built on still holds what it read; one it read as null must still be empty. */
export const isUnchanged = (stored: JsonObject, unchanged: JsonObject): boolean =>
  Object.keys(unchanged).every((property) => isStillThere(stored, unchanged, property));

const isStillThere = (stored: JsonObject, unchanged: JsonObject, property: string): boolean => {
  const read = columnValueAt(unchanged, property);
  const now = columnValueAt(stored, property);
  return read.value === null ? now.value === null : isEqualInColumn(now, read);
};

/** The names of the properties that hold something else after a change. One without a value is as good as absent. */
export const changedPropertiesOf = (before: JsonObject, after: JsonObject): readonly string[] =>
  [...new Set([...Object.keys(before), ...Object.keys(after)])].filter(
    (property) => !isSameAt(before, after, property),
  );

const isSameAt = (before: JsonObject, after: JsonObject, property: string): boolean => {
  const [former, present] = [columnValueAt(before, property), columnValueAt(after, property)];
  return isScalar(former.value) && isScalar(present.value)
    ? former.value === present.value || isEqualInColumn(former, present)
    : isSameJson(former.value, present.value);
};

const isScalar = (value: Json): boolean => typeof value !== "object" || value === null;

import type { Json, JsonObject } from "@de-braighter/hexagon-core";
import { decimalOrderOf } from "./decimal.ts";
import { numberTextAt } from "./exact-json.ts";

/** A value of a column with the object that holds it, so that a decimal keeps all its digits. */
export interface ColumnValue {
  readonly value: Json;
  readonly holder: JsonObject;
  readonly key: string;
}

export const columnValueAt = (holder: JsonObject, key: string): ColumnValue => ({
  value: Object.hasOwn(holder, key) ? (holder[key] ?? null) : null,
  holder,
  key,
});

/**
 * The order of two values that are not null, as the SQL store compares them: numbers by their value, texts by the
 * codes of their characters, false before true. Values of two kinds do not meet in one column.
 */
export const columnOrderOf = (first: ColumnValue, second: ColumnValue): number => {
  if (typeof first.value === "number" && typeof second.value === "number") {
    return decimalOrderOf(
      numberTextAt(first.holder, first.key, first.value),
      numberTextAt(second.holder, second.key, second.value),
    );
  }
  const one = String(first.value);
  const other = String(second.value);
  if (one === other) {
    return 0;
  }
  return one < other ? -1 : 1;
};

/** Whether a column holds this value, as `column = ?` asks it; null never equals anything. */
export const isEqualInColumn = (first: ColumnValue, second: ColumnValue): boolean =>
  first.value !== null && second.value !== null && columnOrderOf(first, second) === 0;

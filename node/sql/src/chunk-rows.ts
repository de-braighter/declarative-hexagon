import type { Row } from "./values.ts";

/** A column of a row of the stores of chunks, read as the type its table gives it. */
export const textAt = (row: Row, column: string): string => {
  const value = row[column];
  if (typeof value !== "string") {
    throw new TypeError(`the column ${column} holds no text`);
  }
  return value;
};

export const textOrNullAt = (row: Row, column: string): string | null =>
  row[column] === null ? null : textAt(row, column);

/** A bigint, which the driver answers as text, so that it counts as far as Java's long. */
export const longAt = (row: Row, column: string): bigint => BigInt(textAt(row, column));

export const isTrueAt = (row: Row, column: string): boolean => {
  const value = row[column];
  if (typeof value !== "boolean") {
    throw new TypeError(`the column ${column} holds no boolean`);
  }
  return value;
};

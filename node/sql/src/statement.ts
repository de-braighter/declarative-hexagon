import type { SqlValue } from "./values.ts";

/** The values of a statement as it is written: each one bound gets the next mark, $1, $2 and on. */
export interface Bound {
  readonly values: (SqlValue | number)[];
  /** Binds a value and answers its mark. */
  mark(value: SqlValue | number): string;
}

export const boundOf = (values: readonly (SqlValue | number)[] = []): Bound => {
  const bound: (SqlValue | number)[] = [...values];
  return {
    values: bound,
    mark: (value) => {
      bound.push(value);
      return `$${bound.length}`;
    },
  };
};

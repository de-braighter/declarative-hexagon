/**
 * A table, or one of its columns, as an entry of the migrations names it: `table` or `table.column`. A name holds no
 * dot, so the text of a place is the place itself, and a set of texts is a set of places.
 */
export interface Place {
  readonly table: string;
  readonly column?: string;
}

export const placeOf = (text: string): Place => {
  const dot = text.indexOf(".");
  return dot < 0 ? { table: text } : { table: text.slice(0, dot), column: text.slice(dot + 1) };
};

export const placeTextOf = (place: Place): string =>
  place.column === undefined ? place.table : `${place.table}.${place.column}`;

/** The name of the column, or of the table where the place is a table. */
export const lastNameOf = (place: Place): string => place.column ?? place.table;

export const columnPlaceOf = (table: string, column: string): Place => ({ table, column });

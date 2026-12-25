import type { ChangeState } from "./change-state.ts";
import type { Place } from "./migration-place.ts";

/** Whether the database holds the table, or the column. What an entry names and it lacks is skipped. */
export const isHeld = (change: ChangeState, place: Place): boolean => {
  const columns = change.made.columnsByTable.get(place.table);
  return columns !== undefined && (place.column === undefined || columns.has(place.column));
};

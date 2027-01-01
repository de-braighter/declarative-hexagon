import { type JsonObject, textAt } from "@de-braighter/hexagon-core";
import type { DueQuestion } from "./store.ts";

/** The ids of the items that are due, as the SQL store finds them: by the codes of their letters. */
export const dueIdsIn = (
  items: readonly JsonObject[],
  { state, states, date, latest, behind, limit }: DueQuestion,
): readonly string[] =>
  items
    .filter((item) => states.includes(textAt(item, state)) && isReached(item, date, latest))
    .map((item) => textAt(item, "id"))
    .sort()
    .filter((id) => id > behind)
    .slice(0, limit);

/** An item without the date is never due. */
const isReached = (item: JsonObject, date: string, latest: string): boolean =>
  (item[date] ?? null) !== null && textAt(item, date) <= latest;

import {
  type Json,
  type JsonObject,
  membersOf,
  objectOfMembers,
  type Resource,
} from "@de-braighter/hexagon-core";
import { carryIntegerTexts } from "./integer-texts.ts";

/**
 * The item as a store of one column per property gives it back: its properties in the order of the columns, and
 * none without a value, since an absent property and an empty column are the same thing.
 */
export const storedItemOf = (resource: Resource, values: JsonObject): JsonObject => {
  const valuesByName = new Map(membersOf(values));
  const members: (readonly [string, Json])[] = [];
  for (const property of resource.columns.keys()) {
    const value = valuesByName.get(property);
    if (value !== undefined && value !== null) {
      members.push([property, value]);
    }
  }
  const item = objectOfMembers(members, values);
  carryIntegerTexts(
    values,
    item,
    members.map(([name]) => name),
  );
  return item;
};

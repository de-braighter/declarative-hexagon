import { isList, isObject, type Json, membersOf, textAt } from "@de-braighter/hexagon-core";

/**
 * Where a value stands, so that its text is known as Java's tree knows it: a decimal or a long number keeps the
 * digits it was read with only beside its holder.
 */
export interface Place {
  readonly holder: Json | undefined;
  readonly key: string;
}

/** The value at a member, or undefined where Jackson's path finds a missing node. */
export const valueInPlace = (place: Place): Json | undefined => {
  const { holder, key } = place;
  if (isList(holder)) {
    return holder[Number(key)];
  }
  return membersOf(holder).find(([name]) => name === key)?.[1];
};

/** The member of a value as a place, as Jackson's path(name) leads there. */
export const placeAt = (holder: Json | undefined, key: string): Place => ({ holder, key });

/** What stands at a member, as a value that later steps read from. */
export const memberAt = (holder: Json | undefined, key: string): Json | undefined =>
  isObject(holder) ? valueInPlace(placeAt(holder, key)) : undefined;

/** Jackson's asText(): a text, a number or a boolean as its text, null as "null", nothing else as an empty text. */
export const textOfPlace = (place: Place): string => {
  const value = valueInPlace(place);
  return value === undefined ? "" : textAt(place.holder, place.key);
};

/** Jackson's asText(fallback): the fallback where nothing stands or null stands, else asText(). */
export const textOr = (holder: Json | undefined, key: string, fallback: string): string => {
  const value = isObject(holder) ? valueInPlace(placeAt(holder, key)) : undefined;
  return value === undefined || value === null ? fallback : textAt(holder, key);
};

/** Jackson's asText(fallback) where the fallback may be null, as the title of a contract that names none. */
export const textOrNull = (holder: Json | undefined, key: string, fallback: string | null): string | null => {
  const value = isObject(holder) ? valueInPlace(placeAt(holder, key)) : undefined;
  return value === undefined || value === null ? fallback : textAt(holder, key);
};

/** The names of an object in the order of its file, as Jackson's fieldNames gives them; none of anything else. */
export const namesOf = (value: Json | undefined): readonly string[] => membersOf(value).map(([name]) => name);

/** Whether an object has a member, also one that holds null, as Jackson's has(name) tells it. */
export const hasMember = (value: Json | undefined, name: string): boolean => namesOf(value).includes(name);

/** The texts of the values that Jackson's forEach visits: the elements of a list, the members' values of an object. */
export const visitedTextsOf = (value: Json | undefined): readonly string[] =>
  visitedValuesOf(value).map((visited) => visited.text);

/** A value that Jackson's forEach visits, with its text as asText() gives it. */
export interface Visited {
  readonly text: string;
  readonly value: Json;
}

/** The values that Jackson's forEach visits, each with its text. */
export const visitedValuesOf = (value: Json | undefined): readonly Visited[] => {
  const keys = isList(value) ? [...value.keys()].map(String) : namesOf(value);
  const visitedOf = (key: string): Visited => ({
    text: textOfPlace(placeAt(value, key)),
    value: valueInPlace(placeAt(value, key)) ?? null,
  });
  return keys.map(visitedOf);
};

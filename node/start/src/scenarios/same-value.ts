import { isList, isObject, type Json, memberOf, membersOf, sizeOf, textAt } from "@de-braighter/hexagon-core";
import { decimalOrderOf } from "@de-braighter/hexagon-flow";

/** A member of an object, or an element of a list by its position; the holder knows every digit of a number. */
export interface Place {
  readonly holder: Json;
  readonly key: string;
}

export const valueInPlaceOf = ({ holder, key }: Place): Json | undefined =>
  isList(holder) ? holder[Number(key)] : memberOf(holder, key);

/** Whether an answer holds what is expected. Numbers count by their value, and nothing is the same as null. */
export const isSameValue = (expectedPlace: Place, foundPlace: Place): boolean => {
  const expected = valueInPlaceOf(expectedPlace) ?? null;
  const found = valueInPlaceOf(foundPlace) ?? null;
  if (typeof expected === "number" && typeof found === "number") {
    const { holder, key } = foundPlace;
    return decimalOrderOf(textAt(expectedPlace.holder, expectedPlace.key), textAt(holder, key)) === 0;
  }
  if (isList(expected)) {
    return isList(found) && isSameIn([...expected.keys()].map(String), expected, found);
  }
  if (isObject(expected)) {
    return (
      isObject(found) &&
      isSameIn(
        membersOf(expected).map(([name]) => name),
        expected,
        found,
      )
    );
  }
  return expected === found;
};

const isSameIn = (keys: readonly string[], expected: Json, found: Json): boolean =>
  keys.length === sizeOf(found) &&
  keys.every(
    (key) =>
      valueInPlaceOf({ holder: found, key }) !== undefined &&
      isSameValue({ holder: expected, key }, { holder: found, key }),
  );

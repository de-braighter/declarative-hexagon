import { isObject, type Json, membersOf, SchemaType, typeOf } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { hasChoices, isValueOf } from "./layout.ts";
import { memberAt } from "./node-text.ts";

/**
 * How a page writes a value: words for the values of a choice, and the decimal places of a number, as Java's Layout
 * draws them. The value itself stays what the contract says. A member of the wrong form is left out here, since the
 * schema of ui.yaml names it.
 */

/** The most decimal places that ui.yaml may ask for, as its schema says. */
const MOST_DECIMALS = 18;

const NUMBERS: ReadonlySet<string> = new Set([SchemaType.integer, SchemaType.number]);

/** Words for the values of a choice. Only a value that the contract names may have them. */
export const addValues = (
  drawing: Drawing,
  where: string,
  property: Json,
  own: Json | undefined,
  field: ViewObject,
): void => {
  const given = memberAt(own, "values");
  if (!isObject(given)) {
    return;
  }
  if (!hasChoices(property)) {
    drawing.problems.push(`${where}: values: only a choice has words for its values`);
    return;
  }
  for (const [value] of membersOf(given)) {
    if (!isValueOf(property, value)) {
      drawing.problems.push(`${where}: values: the contract has no value '${value}'`);
    }
  }
  field.values = wordsOfValues(property, given);
};

/** The words of a property for the values that its search takes too. The field of the property names the mistakes. */
export const addValuesOfSearch = (schema: Json, own: Json | undefined, shown: ViewObject): void => {
  const given = memberAt(own, "values");
  if (isObject(given) && hasChoices(schema)) {
    shown.values = wordsOfValues(schema, given);
  }
};

const wordsOfValues = (choice: Json, given: Json): Json =>
  Object.fromEntries(
    membersOf(given).filter(
      ([value, words]) => typeof words === "string" && words !== "" && isValueOf(choice, value),
    ),
  );

/** The least number of decimal places that the page shows for a number. */
export const addDecimals = (
  drawing: Drawing,
  where: string,
  property: Json,
  own: Json | undefined,
  field: ViewObject,
): void => {
  const given = memberAt(own, "decimals");
  if (!isPlaces(given)) {
    return;
  }
  if (!NUMBERS.has(typeOf(property))) {
    drawing.problems.push(`${where}: decimals: only a number has decimal places`);
    return;
  }
  field.decimals = given;
};

const isPlaces = (given: Json | undefined): given is number =>
  typeof given === "number" && Number.isInteger(given) && given >= 0 && given <= MOST_DECIMALS;

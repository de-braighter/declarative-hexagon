import {
  elementTextsOf,
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  objectOfMembers,
  SchemaType,
  typeOf,
} from "@de-braighter/hexagon-core";
import { decimalOrderOf, isMultipleText, isWholeText, numberTextAt } from "@de-braighter/hexagon-flow";
import type { Mistake } from "./mistake.ts";
import { pointerOf } from "./pointer.ts";

/**
 * The keywords of JSON Schema that bound a number. The Java build judges them on BigDecimal, every digit counted;
 * ajv judges them on a double, so -1e-400 would pass a minimum of 0. They are taken out of the schema that ajv
 * reads, and judged here on the texts of the numbers instead.
 */
const NumberBound = {
  minimum: "minimum",
  maximum: "maximum",
  exclusiveMinimum: "exclusiveMinimum",
  exclusiveMaximum: "exclusiveMaximum",
  multipleOf: "multipleOf",
} as const;
/**
 * An integer property is judged here once more: ajv reads 1e-400 as the double 0, which is whole. A decimal that
 * no double makes whole, such as 1.5, is ajv's to refuse, so that it is named once.
 */
const WHOLE = "type";
type NumberBound = (typeof NumberBound)[keyof typeof NumberBound];

/** The range of a long of Java, which the layers below hold an integer in, as the Java build bounds it. */
const LEAST_LONG = String(-(2n ** 63n));
const MOST_LONG = String(2n ** 63n - 1n);

/** A bound of a property: its keyword and the exact text of its number. */
interface Bound {
  readonly keyword: NumberBound | typeof WHOLE;
  readonly text: string;
}

/** The schema of a property without the bounds of a number, which ajv would judge on doubles. */
export const withoutBoundsOf = (property: Json): Json =>
  isObject(property) && isNumeric(property)
    ? objectOfMembers(
        membersOf(property).filter(([name]) => !isBound(name)),
        property,
      )
    : property;

/** The bounds of each numeric property, an integer bounded to a long where the contract sets no bound. */
export const boundsByPropertyOf = (
  properties: ReadonlyMap<string, Json>,
): ReadonlyMap<string, readonly Bound[]> =>
  new Map(
    [...properties]
      .filter(([, property]) => isObject(property) && isNumeric(property))
      .map(([name, property]) => [
        name,
        boundsOf(property as JsonObject), // filtered to objects just above
      ]),
  );

const boundsOf = (property: JsonObject): readonly Bound[] => {
  const written = membersOf(property)
    .filter(([name, value]) => isBound(name) && typeof value === "number")
    .map(([name, value]) => ({
      keyword: name as NumberBound,
      text: numberTextAt(property, name, value as number),
    })); // checked by isBound and typeof
  if (typeOf(property) !== SchemaType.integer) {
    return written;
  }
  return [
    ...(mayBeDecimal(property) ? [] : [{ keyword: WHOLE, text: SchemaType.integer } as const]),
    ...written,
    ...(written.some(isLower) ? [] : [{ keyword: NumberBound.minimum, text: LEAST_LONG }]),
    ...(written.some(isUpper) ? [] : [{ keyword: NumberBound.maximum, text: MOST_LONG }]),
  ];
};

/** The mistakes of the numbers of an item against the bounds of their properties, in the words of the Java build. */
export const boundMistakesOf = (
  given: JsonObject,
  boundsByProperty: ReadonlyMap<string, readonly Bound[]>,
): readonly Mistake[] =>
  membersOf(given).flatMap(([name, value]) =>
    typeof value === "number"
      ? (boundsByProperty.get(name) ?? [])
          .filter((bound) => !isWithin(numberTextAt(given, name, value), bound))
          .map((bound) => ({
            path: pointerOf([name]),
            property: name,
            at: pointerOf([name]),
            message: messageOf(bound),
          }))
      : [],
  );

const isWithin = (text: string, bound: Bound): boolean => {
  if (bound.keyword === WHOLE) {
    return isWholeText(text) || !Number.isInteger(Number(text));
  }
  const order = decimalOrderOf(text, bound.text);
  switch (bound.keyword) {
    case NumberBound.minimum:
      return order >= 0;
    case NumberBound.maximum:
      return order <= 0;
    case NumberBound.exclusiveMinimum:
      return order > 0;
    case NumberBound.exclusiveMaximum:
      return order < 0;
    case NumberBound.multipleOf:
      return isMultipleText(text, bound.text);
  }
};

const messageOf = (bound: Bound): string => {
  switch (bound.keyword) {
    case WHOLE:
      return "number found, integer expected";
    case NumberBound.minimum:
      return `must have a minimum value of ${bound.text}`;
    case NumberBound.maximum:
      return `must have a maximum value of ${bound.text}`;
    case NumberBound.exclusiveMinimum:
      return `must have an exclusive minimum value of ${bound.text}`;
    case NumberBound.exclusiveMaximum:
      return `must have an exclusive maximum value of ${bound.text}`;
    case NumberBound.multipleOf:
      return `must be multiple of ${bound.text}`;
  }
};

/** Of the types [integer, number], the second one takes a decimal. */
const mayBeDecimal = (property: JsonObject): boolean =>
  elementTextsOf(memberOf(property, "type")).includes(SchemaType.number);

const isBound = (name: string): boolean => Object.values<string>(NumberBound).includes(name);
const isNumeric = (property: JsonObject): boolean =>
  [SchemaType.integer, SchemaType.number].some((type) => type === typeOf(property));
const isLower = (bound: Bound): boolean =>
  bound.keyword === NumberBound.minimum || bound.keyword === NumberBound.exclusiveMinimum;
const isUpper = (bound: Bound): boolean =>
  bound.keyword === NumberBound.maximum || bound.keyword === NumberBound.exclusiveMaximum;

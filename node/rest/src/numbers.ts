import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  membersOf,
  noteIntegerText,
  noteWritten,
  SchemaType,
  typeOf,
  writtenOf,
} from "@de-braighter/hexagon-core";
import {
  invalidPlaceProblemOf,
  invalidPropertyProblemOf,
  isWholeText,
  numberTextAt,
  type Problem,
  placesOf,
  plainTextOf,
} from "@de-braighter/hexagon-flow";
import { Judged } from "./mistake.ts";
import { pointerOf } from "./pointer.ts";

/** As many digits before or after the point as a rule may use. */
const MOST_DIGITS = 1000;

/** The range of a long of Java, as texts, since a JavaScript number cannot hold its ends. */
const LONG_DIGITS = 19;
const LEAST_LONG = -(2n ** 63n);
const MOST_LONG = 2n ** 63n - 1n;

/**
 * The numbers of a request, before the contract judges them, since a few signs of JSON can stand for a number that
 * nothing can handle. Refuses what cannot be written again, and turns a whole decimal such as 2.0 or 1e3 into the
 * integer that the contract asks for.
 */
export const checkNumbers = (given: JsonObject, known: ReadonlyMap<string, Json>, judged: Judged): void => {
  for (const [name, value] of membersOf(given)) {
    const steps = stepsBeyondOf(given, name, value);
    if (steps !== undefined) {
      throw numberProblemOf(steps, judged, `has a number of more than ${MOST_DIGITS} digits`);
    }
    const decimal = writtenOf(given).decimalTexts.get(name);
    if (decimal !== undefined && typeOf(known.get(name)) === SchemaType.integer) {
      makeInteger(given, name, decimal, judged);
    }
  }
};

/** @param steps the names and positions that lead to the number, first the property */
const numberProblemOf = (steps: readonly string[], judged: Judged, message: string): Problem => {
  const [property = ""] = steps;
  return judged === Judged.body
    ? invalidPlaceProblemOf(property, pointerOf(steps), message)
    : invalidPropertyProblemOf(property, message);
};

/** The names and positions that lead to the first number that is too long, or undefined without any. */
const stepsBeyondOf = (holder: object, key: string, value: Json): readonly string[] | undefined => {
  if (typeof value === "number") {
    const { whole, fraction } = placesOf(numberTextAt(holder, key, value));
    return whole > MOST_DIGITS || fraction > MOST_DIGITS ? [key] : undefined;
  }
  for (const [name, inner] of innerValuesOf(value)) {
    const steps = stepsBeyondOf(value as object, name, inner); // only a list or an object has inner values
    if (steps !== undefined) {
      return [key, ...steps];
    }
  }
  return undefined;
};

const innerValuesOf = (value: Json): readonly (readonly [string, Json])[] => {
  if (isList(value)) {
    return value.map((element, position) => [String(position), element] as const);
  }
  return isObject(value) ? membersOf(value) : [];
};

/** A whole decimal becomes the integer; one that is not whole stays, and the contract says so. */
const makeInteger = (given: JsonObject, name: string, decimal: string, judged: Judged): void => {
  if (!isWholeText(decimal)) {
    return;
  }
  const { whole } = placesOf(decimal);
  const integer = whole <= LONG_DIGITS ? BigInt(plainTextOf(decimal)) : undefined;
  if (integer === undefined || integer < LEAST_LONG || integer > MOST_LONG) {
    throw numberProblemOf([name], judged, "is out of range");
  }
  const written = writtenOf(given);
  const decimalTexts = new Map(written.decimalTexts);
  decimalTexts.delete(name);
  noteWritten(given, { names: written.names, decimalTexts });
  if (!Number.isSafeInteger(Number(integer))) {
    noteIntegerText(given, name, String(integer));
  }
};

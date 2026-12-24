import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  membersOf,
  noteWritten,
  typeOf,
  writtenOf,
} from "@de-braighter/hexagon-core";
import {
  integerTextAt,
  invalidPropertyProblemOf,
  isWholeText,
  numberTextAt,
  placesOf,
  plainTextOf,
} from "@de-braighter/hexagon-flow";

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
export const checkNumbers = (given: JsonObject, known: ReadonlyMap<string, Json>): void => {
  for (const [name, value] of membersOf(given)) {
    if (isBeyond(given, name, value)) {
      throw invalidPropertyProblemOf(name, `has a number of more than ${MOST_DIGITS} digits`);
    }
    const decimal = writtenOf(given).decimalTexts.get(name);
    if (decimal !== undefined && typeOf(known.get(name)) === "integer") {
      makeInteger(given, name, decimal);
    }
    checkLong(given, name, known.get(name));
  }
};

const isBeyond = (holder: object, key: string, value: Json): boolean => {
  if (typeof value === "number") {
    const { whole, fraction } = placesOf(numberTextAt(holder, key, value));
    return whole > MOST_DIGITS || fraction > MOST_DIGITS;
  }
  if (isList(value)) {
    return value.some((element, position) => isBeyond(value, String(position), element));
  }
  return isObject(value) && membersOf(value).some(([name, member]) => isBeyond(value, name, member));
};

/** A whole decimal becomes the integer; one that is not whole stays, and the contract says so. */
const makeInteger = (given: JsonObject, name: string, decimal: string): void => {
  if (!isWholeText(decimal)) {
    return;
  }
  const { whole } = placesOf(decimal);
  const integer = whole <= LONG_DIGITS ? BigInt(plainTextOf(decimal)) : undefined;
  if (integer === undefined || integer < LEAST_LONG || integer > MOST_LONG) {
    throw invalidPropertyProblemOf(name, "is out of range");
  }
  const written = writtenOf(given);
  const decimalTexts = new Map(written.decimalTexts);
  decimalTexts.delete(name);
  noteWritten(given, { names: written.names, decimalTexts });
};

/**
 * A whole number beyond a long, which the contract's bounds of 64 bits refuse. A JavaScript number rounds it to
 * the bound itself, so the check of the schema would let it through; the digits decide here instead.
 */
const checkLong = (given: JsonObject, name: string, declared: Json | undefined): void => {
  const text = integerTextAt(given, name);
  if (text === undefined || typeOf(declared) !== "integer") {
    return;
  }
  const integer = BigInt(text);
  if (integer > MOST_LONG) {
    throw invalidPropertyProblemOf(name, `must have a maximum value of ${MOST_LONG}`);
  }
  if (integer < LEAST_LONG) {
    throw invalidPropertyProblemOf(name, `must have a minimum value of ${LEAST_LONG}`);
  }
};

/** The library's `cat`, `substr`, `missing` and `missing_some`. */
import { fail, type Operation, ofValues } from "./evaluation.ts";
import { javaIntOf } from "./java-numbers.ts";
import {
  distinctValuesOf,
  isJavaEqual,
  isLogicList,
  isLogicMap,
  javaDoubleTextOf,
  javaTextOf,
  type LogicMap,
  type LogicValue,
} from "./java-values.ts";
import { Operator } from "./logic-node.ts";

const WHOLE_SUFFIX = ".0";

/** `cat` writes a double whose text ends in `.0` as the `int` it casts to, and every other value by `toString`. */
function pieceOf(value: LogicValue): string {
  if (typeof value === "number" && javaDoubleTextOf(value).endsWith(WHOLE_SUFFIX)) {
    return String(javaIntOf(value));
  }
  return javaTextOf(value) ?? fail('Cannot invoke "Object.toString()" on null');
}

const concatenationOf = (values: readonly LogicValue[]): string => values.map(pieceOf).join("");

function substringOf(values: readonly LogicValue[]): string {
  const [value = null, start = null, length = null] = values;
  if (typeof start !== "number") {
    return fail("second argument to substr must be a number");
  }
  const text = javaTextOf(value) ?? fail('Cannot invoke "Object.toString()" on null');
  if (values.length === 2) {
    return substringIn(text, openBoundsOf(text, javaIntOf(start)));
  }
  if (typeof length !== "number") {
    return fail("third argument to substr must be an integer");
  }
  return substringIn(text, boundsOf(text, javaIntOf(start), javaIntOf(length)));
}

const substringIn = (text: string, bounds: readonly [number, number] | undefined): string =>
  bounds === undefined ? "" : javaSubstringOf(text, bounds[0], bounds[1]);

function openBoundsOf(text: string, start: number): readonly [number, number] | undefined {
  const from = start < 0 ? text.length + start : start;
  return from < 0 ? undefined : [from, text.length];
}

/** The bounds of `substr` with a length, in Java's `int`, whose addition wraps. */
function boundsOf(text: string, start: number, length: number): readonly [number, number] | undefined {
  const from = start < 0 ? text.length + start : start;
  // Java's `int` addition wraps, which `| 0` writes.
  const to = length < 0 ? text.length + length : (length + from) | 0;
  return from > to || to > text.length ? undefined : [from, to];
}

/** Java's `String.substring`, which throws where a bound lies outside the text or the start after the end. */
function javaSubstringOf(text: string, from: number, to: number): string {
  if (from < 0 || to > text.length || from > to) {
    return fail(`Range [${from}, ${to}) out of bounds for length ${text.length}`);
  }
  return text.slice(from, to);
}

/** The names a mapping holds, a mapping inside named by its path: Java's `getFlatKeys`. */
function flatNamesOf(map: LogicMap, prefix: string): string[] {
  const names: string[] = [];
  for (const [name, value] of map) {
    if (isLogicMap(value)) {
      names.push(...flatNamesOf(value, `${prefix}${name}.`));
    } else {
      names.push(prefix + name);
    }
  }
  return names;
}

function missingOf(options: readonly LogicValue[], data: LogicMap): LogicValue[] {
  const present: LogicValue[] = flatNamesOf(data, "");
  return distinctValuesOf(options).filter((option) => !present.some((name) => isJavaEqual(name, option)));
}

const missingAllOf = (values: readonly LogicValue[], data: LogicValue): LogicValue =>
  isLogicMap(data) ? missingOf(values, data) : values;

function missingSomeOf(values: readonly LogicValue[], data: LogicValue): LogicValue {
  const [needed = null, options = null] = values;
  if (values.length < 2 || !isLogicList(options) || typeof needed !== "number") {
    return fail(
      "missing_some expects first argument to be an integer and the second argument to be an array",
    );
  }
  if (!isLogicMap(data)) {
    return javaIntOf(needed) <= 0 ? [] : options;
  }
  const missing = missingOf(options, data);
  return options.length - missing.length >= javaIntOf(needed) ? [] : missing;
}

export const textOperations: ReadonlyMap<Operator, Operation> = new Map([
  [Operator.concatenate, ofValues(concatenationOf)],
  [Operator.substring, ofValues(substringOf)],
  [Operator.missing, ofValues(missingAllOf)],
  [Operator.missingSome, ofValues(missingSomeOf)],
]);

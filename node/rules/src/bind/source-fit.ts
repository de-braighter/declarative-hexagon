import { type Action, type Entry, type Operation, segmentOf } from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";
import type { Type } from "../type.ts";
import { isBooleanAt, isRequiredIn } from "./json-values.ts";
import { misfitOf } from "./rule-fit.ts";
import { sortedOf } from "./source-reads.ts";
import { isAlwaysGiven } from "./stored-inputs.ts";

/** The name behind the first dot of a source, such as `price` in `proposed.price`. */
export const propertyOf = (source: string): string => source.slice(source.indexOf(".") + 1);

/** A property of the item that is there in every call unless it is optional, and whose values the rule takes. */
export function requireSchemaFits(entry: Entry, source: string, expected: Type, isOptional: boolean): void {
  const property = propertyOf(source);
  const isStored = source.startsWith("stored.");
  const schema = entry.properties.get(property);
  const isOffered =
    schema !== undefined &&
    !isBooleanAt(schema, isStored ? "writeOnly" : "readOnly") &&
    (isOptional || (!isBooleanAt(schema, "nullable") && isRequiredIn(entry, property)));
  const offered = isStored ? "readable" : "writable";
  const what = isOptional ? offered : `required ${offered} non-null`;
  require(isOffered, `expected a ${what} source, got '${source}'`);
  const misfit = misfitOf(schema, expected, entry.schema, isOptional);
  require(misfit === undefined, `source '${source}' ${misfit}`);
}

/** An action writes its input into the item as it came, so the rule meets what the input allows. */
export function requireSetsFit(
  transitions: ReadonlyMap<string, Action>,
  source: string,
  expected: Type,
  isOptional: boolean,
): void {
  for (const [action, { set, input }] of sortedOf(transitions)) {
    const name = set.get(propertyOf(source));
    const schema = name === undefined ? undefined : input?.properties.get(name);
    if (input !== undefined && schema !== undefined) {
      const misfit = misfitOf(schema, expected, input.schema, isOptional);
      const setting = `the action '${action}' sets it from the input '${name}'`;
      require(misfit === undefined, `source '${source}': ${setting}, which ${misfit}`);
    }
  }
}

/** An input of an action that every call gives unless it is optional, and whose values the rule takes. */
export function requireInputFits(
  entry: Entry,
  action: Operation,
  source: string,
  expected: Type,
  isOptional: boolean,
): void {
  const property = propertyOf(source);
  const segment = segmentOf(action);
  const input = entry.inputs.get(segment);
  const schema = input?.properties.get(property);
  const isKnown = input !== undefined && schema !== undefined;
  require(isKnown, `source '${source}': the action '${segment}' takes no such input`);
  const isGiven = !isBooleanAt(schema, "readOnly") && (isOptional || isAlwaysGiven(input, property));
  const what = isOptional ? "writable" : "required";
  require(isGiven, `expected a ${what} input of the action '${segment}', got '${source}'`);
  const misfit = misfitOf(schema, expected, input.schema, isOptional);
  require(misfit === undefined, `source '${source}' ${misfit}`);
}

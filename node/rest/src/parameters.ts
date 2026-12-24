import {
  integerTextAt,
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  noteIntegerText,
  noteWritten,
  objectOfMembers,
  type Resource,
  textAt,
  writtenOf,
} from "@de-braighter/hexagon-core";
import { invalidProblemOf, invalidPropertyProblemOf } from "@de-braighter/hexagon-flow";
import { Judged } from "./mistake.ts";
import { checkNumbers } from "./numbers.ts";
import { parameterValueOf } from "./parameter-value.ts";
import type { Check } from "./schema-check.ts";

/**
 * Everything the contract says about the query parameters of a list: their names, types, limits and defaults.
 * An unknown parameter is a mistake of the caller, a missing one takes its default, and a required one must be there.
 */
export const parametersOf = (
  resource: Resource,
  query: JsonObject,
  check: Check,
  declared: ReadonlyMap<string, Json>,
): JsonObject => {
  for (const [name] of membersOf(query)) {
    if (!resource.parameters.has(name)) {
      throw invalidProblemOf(`The contract has no query parameter '${name}'`);
    }
  }
  const members: (readonly [string, Json])[] = [];
  const decimalTexts = new Map<string, string>();
  const integerTexts = new Map<string, string>();
  for (const [name, parameter] of resource.parameters) {
    const schema = memberOf(parameter, "schema");
    if (Object.hasOwn(query, name)) {
      // What arrives over HTTP is text, of the type the contract declares.
      const { value, decimalText, integerText } = parameterValueOf(
        name,
        textAt(schema, "type"),
        textAt(query, name),
      );
      members.push([name, value]);
      noteDecimal(decimalTexts, name, decimalText);
      noteDecimal(integerTexts, name, integerText);
    } else if (memberOf(schema, "default") !== undefined) {
      members.push([name, memberOf(schema, "default") ?? null]);
      noteDecimal(decimalTexts, name, defaultTextOf(schema));
      noteDecimal(integerTexts, name, isObject(schema) ? integerTextAt(schema, "default") : undefined);
    } else if (memberOf(parameter, "required") === true) {
      throw invalidPropertyProblemOf(name, "is required");
    }
  }
  const parameters = objectOfMembers(members);
  noteWritten(parameters, { names: members.map(([name]) => name), decimalTexts });
  for (const [name, text] of integerTexts) {
    noteIntegerText(parameters, name, text);
  }
  checkNumbers(parameters, declared, Judged.parameters);
  check(parameters);
  return parameters;
};

const noteDecimal = (decimalTexts: Map<string, string>, name: string, text: string | undefined): void => {
  if (text !== undefined) {
    decimalTexts.set(name, text);
  }
};

const defaultTextOf = (schema: Json | undefined): string | undefined =>
  isObject(schema) ? writtenOf(schema).decimalTexts.get("default") : undefined;

import {
  isList,
  isObject,
  isSameJson,
  type Json,
  type JsonObject,
  memberOf,
} from "@de-braighter/hexagon-core";
import { namesOf, placeAt, valueInPlace } from "./node-text.ts";

/** A keyword that judges a value by what the schema names beside it, and needs nothing of the walk. */
export type Count = (mistakes: string[], schema: JsonObject, value: Json, path: string) => void;

const judgeRequired: Count = (mistakes, schema, value, path) => {
  const required = memberOf(schema, "required");
  for (const name of isObject(value) && isList(required) ? required.map(String) : []) {
    if (valueInPlace(placeAt(value, name)) === undefined) {
      mistakes.push(`${path}: required property '${name}' not found`);
    }
  }
};

const judgeMinProperties: Count = (mistakes, schema, value, path) => {
  const least = Number(memberOf(schema, "minProperties"));
  if (isObject(value) && namesOf(value).length < least) {
    mistakes.push(`${path}: must have at least ${least} properties`);
  }
};

const judgeMaxProperties: Count = (mistakes, schema, value, path) => {
  const most = Number(memberOf(schema, "maxProperties"));
  if (isObject(value) && namesOf(value).length > most) {
    mistakes.push(`${path}: must have at most ${most} properties`);
  }
};

/** networknt compares a number with the bound of an integer by its whole part; the type names a fraction. */
const wholePartFor = (schema: JsonObject, value: number): number =>
  memberOf(schema, "type") === "integer" ? Math.trunc(value) : value;

const judgeMinimum: Count = (mistakes, schema, value, path) => {
  const least = Number(memberOf(schema, "minimum"));
  if (typeof value === "number" && wholePartFor(schema, value) < least) {
    mistakes.push(`${path}: must have a minimum value of ${least}`);
  }
};

const judgeMaximum: Count = (mistakes, schema, value, path) => {
  const most = Number(memberOf(schema, "maximum"));
  if (typeof value === "number" && wholePartFor(schema, value) > most) {
    mistakes.push(`${path}: must have a maximum value of ${most}`);
  }
};

/** networknt lists the values as JSON, each text in quotes, apart by a comma and a space. */
const judgeEnum: Count = (mistakes, schema, value, path) => {
  const values = memberOf(schema, "enum");
  const known = isList(values) ? values : [];
  if (!known.some((one) => isSameJson(one, value))) {
    const listed = known.map((one) => JSON.stringify(one)).join(", ");
    mistakes.push(`${path}: does not have a value in the enumeration [${listed}]`);
  }
};

export const COUNTS: readonly (readonly [string, Count])[] = [
  ["required", judgeRequired],
  ["minProperties", judgeMinProperties],
  ["maxProperties", judgeMaxProperties],
  ["minimum", judgeMinimum],
  ["maximum", judgeMaximum],
  ["enum", judgeEnum],
];

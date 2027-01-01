import { type Entry, type Json, membersOf } from "@de-braighter/hexagon-core";
import { type Data, textIn } from "../document.ts";
import { InvalidRule, require } from "../invalid.ts";
import { Rational } from "../rational.ts";
import { shapeAloneOf } from "../schemas.ts";
import { Kind, type Type } from "../type.ts";
import { isBooleanAt, isObject, jsonAt, textAt, textOfJson } from "./json-values.ts";
import { outputOf, type RuleOutput, selectedTypeOf } from "./outputs.ts";

const ID = "id";
const FORMAT = "format";
const DATE = "date";
const INT64 = "int64";
const INT32 = "int32";
const INT32_MINIMUM = Rational.of(-(2 ** 31));
const INT32_MAXIMUM = Rational.of(2 ** 31 - 1);

/** The output of a rule that a read-only property of the item stores, checked against the result's contract. */
export function outputPropertyOf(
  entry: Entry,
  state: string | undefined,
  property: string,
  path: string,
  result: Type,
): RuleOutput {
  require(property !== ID && property !== state, `cannot store a rule output in '${property}'`);
  const schema = entry.properties.get(property);
  const isOutput =
    schema !== undefined && isBooleanAt(schema, "readOnly") && !isBooleanAt(schema, "writeOnly");
  require(isOutput, `expected a read-only output property, got '${property}'`);
  const target = targetOf(schema, property);
  const source = selectedTypeOf(result, path);
  const fits = target.kind === source.kind || (target.kind === Kind.number && source.kind === Kind.integer);
  require(fits, `incompatible result path '${path}' for output property '${property}'`);
  const isWithin =
    target.choices.length === 0 ||
    source.choices.length === 0 ||
    source.choices.every((choice) => target.choices.includes(choice));
  require(isWithin, `result path '${path}' includes values outside the output enumeration for '${property}'`);
  return outputOf(path, target, isDateIn(schema));
}

const isDateIn = (schema: Json): boolean =>
  jsonAt(schema, FORMAT) !== undefined && textAt(schema, FORMAT) === DATE;

function targetOf(schema: Json, property: string): Type {
  try {
    const labels = jsonAt(schema, "enum");
    const isTextEnumeration =
      labels === undefined ||
      (Array.isArray(labels) && labels.every((label: Json) => typeof label === "string"));
    require(isTextEnumeration, "expected a string enumeration");
    // Sound: the check of readOnly above has read a member of the schema, so the schema is a mapping.
    return outputTypeOf(dataOf(schema) as ReadonlyMap<string, Data>);
  } catch (failure) {
    throw failure instanceof InvalidRule
      ? new InvalidRule(`output property '${property}': ${failure.message}`)
      : failure;
  }
}

/** A schema as text data, as Java's Rules.schemaMap gives every scalar as its text. */
function dataOf(value: Json): Data {
  if (Array.isArray(value)) {
    return value.map((member: Json, position: number) => dataOfMember(value, position, member));
  }
  if (isObject(value)) {
    return new Map(membersOf(value).map(([name, member]) => [name, dataOfMember(value, name, member)]));
  }
  return textOfJson(value);
}

/** A member as text data; a scalar's text is read from its holder, which knows how its file writes a decimal. */
const dataOfMember = (holder: Json, key: string | number, member: Json): Data =>
  Array.isArray(member) || isObject(member) ? dataOf(member) : textAt(holder, key);

/** The contract of a stored output, as Java's RuleTypes.outputType reads it: a scalar, an int32 within its bounds. */
function outputTypeOf(schema: ReadonlyMap<string, Data>): Type {
  const result = shapeAloneOf(schema);
  const isScalar = !result.nullable && result.kind !== Kind.object && result.kind !== Kind.array;
  require(isScalar, "expected a non-null scalar output contract");
  if (!schema.has(FORMAT)) {
    return result;
  }
  const format = textIn(schema.get(FORMAT), FORMAT);
  if (result.kind === Kind.string && format === DATE) {
    return result;
  }
  require(result.kind === Kind.integer &&
    (format === INT32 || format === INT64), `unsupported output format '${format}'`);
  if (format === INT64) {
    return result;
  }
  return {
    ...result,
    minimum: boundOf(result.minimum, INT32_MINIMUM, (bound) => bound.compare(INT32_MINIMUM) > 0),
    maximum: boundOf(result.maximum, INT32_MAXIMUM, (bound) => bound.compare(INT32_MAXIMUM) < 0),
  };
}

/** The tighter of a declared bound and the bound of int32; only its value counts, as validate reads it. */
function boundOf(declared: string | null, limit: Rational, isTighter: (bound: Rational) => boolean): string {
  return declared !== null && isTighter(Rational.parse(declared)) ? declared : limit.toString();
}

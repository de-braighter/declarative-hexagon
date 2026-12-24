import { isDecimalAt, type Json, membersOf, typeOf, valueAt } from "@de-braighter/hexagon-core";
import { Rational } from "../rational.ts";
import { Kind, type Type } from "../type.ts";
import { integerAt, isBooleanAt, isObject, jsonAt, requires, textAt, textOfJson } from "./json-values.ts";

/**
 * Whether every value that a contract allows is one that a rule takes, in the words of Java's RuleFit. It is asked
 * once at the start, so no value of the wrong form reaches the rule later. What this cannot decide counts as no.
 *
 * @param root the schema in which the references of the first one can be followed
 * @returns what does not fit and where, or undefined
 */
export function misfitOf(schema: Json | undefined, expected: Type, root: Json): string | undefined {
  if (isNullable(resolvedOf(schema, root))) {
    return "may be null, and a rule takes no null for a whole input";
  }
  return misfitAt({ root, at: "" }, schema, expected);
}

/** Where a check stands: the document of the references, and the place inside the input. */
interface Place {
  readonly root: Json;
  readonly at: string;
}

const inside = (place: Place, step: string): Place => ({ ...place, at: `${place.at}/${step}` });
const whereOf = (place: Place): string => (place.at === "" ? "" : ` at ${place.at}`);

/** The type of the rule has an end, so this has one too, even if the schema refers to itself. */
function misfitAt(place: Place, declared: Json | undefined, expected: Type): string | undefined {
  const schema = resolvedOf(declared, place.root);
  if (!expected.nullable && isNullable(schema)) {
    return `may be null${whereOf(place)}, which the rule does not take`;
  }
  const kind = singleTypeOf(schema);
  if (!isCompatible(expected.kind, kind)) {
    const found = kind === "" ? "of no single type" : `of the type ${kind}`;
    return `is ${found}${whereOf(place)}, the rule takes ${expected.kind}`;
  }
  switch (expected.kind) {
    case Kind.array:
      return entriesMisfitOf(place, schema, expected);
    case Kind.object:
      return fieldsMisfitOf(place, schema, expected);
    default:
      return isWithin(limitingSchemasOf(declared, place.root), schema, expected)
        ? undefined
        : `allows values outside the rule input contract${whereOf(place)}`;
  }
}

/** The first of several types says nothing about the others, so then there is none. */
const singleTypeOf = (schema: Json | undefined): string =>
  typeNamesOf(schema).filter((name) => name !== NULL).length > 1 ? "" : typeOf(schema);

const NULL = "null";

const typeNamesOf = (schema: Json | undefined): readonly string[] => {
  const types = jsonAt(schema, "type");
  return Array.isArray(types) ? types.map((name: Json) => textOfJson(name)) : [];
};

const isCompatible = (expected: Kind, kind: string): boolean =>
  kind === expected || (expected === Kind.number && kind === Kind.integer);

function entriesMisfitOf(place: Place, schema: Json | undefined, expected: Type): string | undefined {
  const items = jsonAt(schema, "items");
  if (!isObject(items) || jsonAt(schema, "prefixItems") !== undefined || expected.item === null) {
    return `says nothing about the entries of its list${whereOf(place)}`;
  }
  return misfitAt(inside(place, "*"), items, expected.item);
}

function fieldsMisfitOf(place: Place, schema: Json | undefined, expected: Type): string | undefined {
  for (const name of expected.required) {
    if (!requires(schema, name)) {
      return `does not require ${inside(place, name).at}, which the rule needs`;
    }
  }
  const properties = jsonAt(schema, "properties");
  const isClosed = isClosedObject(schema);
  for (const [name, field] of expected.fields) {
    const misfit = fieldMisfitOf(inside(place, name), jsonAt(properties, name), field, isClosed);
    if (misfit !== undefined) {
      return misfit;
    }
  }
  if (expected.additionalProperties) {
    return undefined;
  }
  if (!isClosed) {
    return `allows fields${whereOf(place)} that the rule does not know`;
  }
  const unknown = membersOf(properties).find(([name]) => !expected.fields.has(name));
  return unknown === undefined
    ? undefined
    : `has the field ${inside(place, unknown[0]).at}, which the rule does not know`;
}

function fieldMisfitOf(
  place: Place,
  property: Json | undefined,
  field: Type,
  isClosed: boolean,
): string | undefined {
  if (property !== undefined) {
    return misfitAt(place, property, field);
  }
  // In a closed object it is never there, and the rule does not require it.
  return isClosed ? undefined : `says nothing about ${place.at}, which the rule reads`;
}

const isClosedObject = (schema: Json | undefined): boolean =>
  jsonAt(schema, "additionalProperties") === false &&
  membersOf(jsonAt(schema, "patternProperties")).length === 0;

export const isNullable = (schema: Json | undefined): boolean =>
  isBooleanAt(schema, "nullable") || typeNamesOf(schema).includes(NULL);

/** The schema that a chain of references leads to, or the schema itself. */
const resolvedOf = (declared: Json | undefined, root: Json): Json | undefined => {
  const last = limitingSchemasOf(declared, root).at(-1);
  // The last one still refers to another only in a circle, or where nothing is there.
  const reference = referenceOf(last);
  return reference === undefined ? last : valueAt(root, reference);
};

/** A schema and those that its references lead to. The limits of each of them hold. */
function limitingSchemasOf(declared: Json | undefined, root: Json): readonly Json[] {
  const schemas: Json[] = [];
  let schema = declared;
  while (schema !== undefined && !schemas.includes(schema)) {
    schemas.push(schema);
    const reference = referenceOf(schema);
    schema = reference === undefined ? undefined : valueAt(root, reference);
  }
  return schemas;
}

/** The pointer of a reference inside the document, or undefined without one. */
const referenceOf = (schema: Json | undefined): string | undefined => {
  const reference = jsonAt(schema, "$ref");
  return typeof reference === "string" && reference.startsWith("#/") ? reference.slice(1) : undefined;
};

/** @param schemas what limits the value together, so one of them is enough for each limit of the rule */
function isWithin(schemas: readonly Json[], schema: Json | undefined, expected: Type): boolean {
  const isInteger = textAt(schema, "type") === Kind.integer;
  const { choices, minimum, maximum, minLength, maxLength } = expected;
  return (
    (choices.length === 0 || schemas.some((one) => hasChoicesWithin(jsonAt(one, "enum"), choices))) &&
    (minimum === null || schemas.some((one) => isBoundWithin(one, LOWER, isInteger, minimum))) &&
    (maximum === null || schemas.some((one) => isBoundWithin(one, UPPER, isInteger, maximum))) &&
    (minLength === null || schemas.some((one) => integerAt(one, "minLength", 0) >= minLength)) &&
    (maxLength === null || schemas.some((one) => isMaxLengthWithin(one, maxLength)))
  );
}

const hasChoicesWithin = (labels: Json | undefined, choices: readonly string[]): boolean =>
  Array.isArray(labels) &&
  labels.length > 0 &&
  labels.every((label: Json) => typeof label === "string" && choices.includes(label));

const isMaxLengthWithin = (schema: Json, maximum: number): boolean =>
  jsonAt(schema, "maxLength") !== undefined && integerAt(schema, "maxLength", 0) <= maximum;

/** A side of a range: its keywords, the step to the first integer inside an exclusive bound, and the comparison. */
interface Side {
  readonly inclusive: string;
  readonly exclusive: string;
  readonly step: Rational;
  readonly isInside: (value: Rational, limit: Rational) => boolean;
}

const LOWER: Side = {
  inclusive: "minimum",
  exclusive: "exclusiveMinimum",
  step: Rational.of(1),
  isInside: (value, limit) => value.compare(limit) >= 0,
};
const UPPER: Side = {
  inclusive: "maximum",
  exclusive: "exclusiveMaximum",
  step: Rational.of(-1),
  isInside: (value, limit) => value.compare(limit) <= 0,
};

/** Whether the schema bounds the value on this side at least as tightly as the rule. */
function isBoundWithin(schema: Json, side: Side, isInteger: boolean, expected: string): boolean {
  const limit = Rational.parse(expected);
  const exclusive = boundAt(schema, side.exclusive);
  const isWholeBound = exclusive !== undefined && isWholeAt(schema, side.exclusive);
  const first = isInteger && isWholeBound ? exclusive.add(side.step) : undefined;
  return [boundAt(schema, side.inclusive), exclusive, first].some(
    (value) => value !== undefined && side.isInside(value, limit),
  );
}

const boundAt = (schema: Json, keyword: string): Rational | undefined =>
  typeof jsonAt(schema, keyword) === "number" ? Rational.parse(textAt(schema, keyword)) : undefined;

/** Whether a number is written as an integer, which 4.0 is not. */
const isWholeAt = (schema: Json, keyword: string): boolean =>
  Number.isInteger(jsonAt(schema, keyword)) && !isDecimalAt(schema, keyword);

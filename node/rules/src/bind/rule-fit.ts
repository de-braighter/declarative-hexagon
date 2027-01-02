import { type Json, membersOf, sizeOf, typeOf, valueAt } from "@de-braighter/hexagon-core";
import { Kind, type Type } from "../type.ts";
import { isBooleanAt, isObject, jsonAt, requires, textOfJson } from "./json-values.ts";
import { isWithin } from "./rule-limits.ts";

/**
 * Whether every value that a contract allows is one that a rule takes, in the words of Java's RuleFit. It is asked
 * once at the start, so no value of the wrong form reaches the rule later. What this cannot decide counts as no.
 *
 * @param root the schema in which the references of the first one can be followed
 * @param isOptional whether something else stands in for a whole value that is missing or null
 * @returns what does not fit and where, or undefined
 */
export function misfitOf(
  schema: Json | undefined,
  expected: Type,
  root: Json,
  isOptional = false,
): string | undefined {
  if (!isOptional && isNullable(schema, root)) {
    return "may be null, and a rule takes no null for a whole input";
  }
  return misfitAt({ root, at: "", isOptional }, schema, expected);
}

/** Where a check stands: the document of the references, and the place inside the input. */
interface Place {
  readonly root: Json;
  readonly at: string;
  /** Whether the whole value may be missing. */
  readonly isOptional: boolean;
}

const inside = (place: Place, step: string): Place => ({ ...place, at: `${place.at}/${step}` });
const whereOf = (place: Place): string => (place.at === "" ? "" : ` at ${place.at}`);

/** The type of the rule has an end, so this has one too, even if the schema refers to itself. */
function misfitAt(place: Place, declared: Json | undefined, expected: Type): string | undefined {
  const schema = resolvedOf(declared, place.root);
  const mayBeNull = expected.nullable || (place.isOptional && place.at === "");
  if (!mayBeNull && allowsNull(schema)) {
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
  jsonAt(schema, "additionalProperties") === false && sizeOf(jsonAt(schema, "patternProperties")) === 0;

/** @param root the schema in which the references of the first one can be followed */
export const isNullable = (schema: Json | undefined, root: Json): boolean =>
  allowsNull(resolvedOf(schema, root));

const allowsNull = (schema: Json | undefined): boolean =>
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

import {
  elementTextsOf,
  isList,
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  SchemaType,
  sizeOf,
  textAt,
  valueAt,
} from "@de-braighter/hexagon-core";
import { Kind, OPEN, type Shape } from "@de-braighter/hexagon-documents";

/** A schema that names itself is followed this deep, then left open. */
const DEEPEST = 8;

/** Keywords that say which of several forms a value has, so that no single form is certain. */
const CHOICES = ["oneOf", "anyOf", "not", "if", "patternProperties"];

const VALUE_TYPES = [SchemaType.string, SchemaType.number, SchemaType.integer, SchemaType.boolean];

/**
 * What the contract says an item holds, read from its JSON Schema, as Java's ItemSchema reads it: the shape that the
 * paths of a definition are checked against, and the item as a document reads it.
 */
export interface ItemSchema {
  /** The schema with its references followed and what allOf adds laid into it. */
  readonly resolvedOf: (schema: Json | undefined) => Json | undefined;
  /** The shape of the item. Where the contract says nothing certain, every path is taken. */
  readonly shape: Shape;
  /** Whether the contract says of every part what it holds, so that an item made from it stands for the real ones. */
  readonly isCertain: boolean;
  /**
   * The item as a document reads it. A property that the contract declares and the item leaves out is held without a
   * value, a list as an empty one and an object with its members, so that a path into it reads nothing.
   */
  readonly completed: (item: JsonObject) => JsonObject;
}

/** @param item the schema of an item, with the components beside it that its references name */
export const itemSchemaOf = (item: JsonObject): ItemSchema => {
  const resolvedOf = resolverOf(item);
  return {
    resolvedOf,
    shape: shapeOf(resolvedOf, item, DEEPEST),
    isCertain: isCertain(resolvedOf, item, DEEPEST),
    completed: (data) => completedObjectOf(resolvedOf, data, resolvedOf(item), DEEPEST),
  };
};

export type Resolver = ItemSchema["resolvedOf"];

const resolverOf = (root: JsonObject): Resolver => {
  const resolvedOf: Resolver = (given) => {
    let schema = given;
    for (let step = 0; step < DEEPEST && textAt(schema, "$ref").startsWith("#/"); step += 1) {
      schema = valueAt(root, textAt(schema, "$ref").slice(1));
    }
    const parts = memberOf(schema, "allOf");
    return isObject(schema) && isList(parts) ? mergedOf(schema, parts.map(resolvedOf)) : schema;
  };
  return resolvedOf;
};

/** The schema with the properties, the required names and the type of these parts laid into it. */
const mergedOf = (schema: JsonObject, parts: readonly (Json | undefined)[]): JsonObject => {
  const all = [schema, ...parts];
  const properties = Object.fromEntries(all.flatMap((part) => membersOf(memberOf(part, "properties"))));
  const required = all.flatMap((part) => elementTextsOf(memberOf(part, "required")));
  const type = all.map((part) => memberOf(part, "type")).find((one) => one !== undefined);
  const { properties: _own, ...others } = schema;
  return {
    ...others,
    ...(sizeOf(properties) === 0 ? {} : { properties }),
    ...(required.length === 0 ? {} : { required }),
    ...(type === undefined ? {} : { type }),
  };
};

export const hasType = (schema: Json | undefined, type: SchemaType): boolean => {
  const types = memberOf(schema, "type");
  return isList(types) ? types.includes(type) : types === type;
};

const isValue = (schema: Json | undefined): boolean => VALUE_TYPES.some((type) => hasType(schema, type));

const hasChoice = (schema: Json | undefined): boolean =>
  CHOICES.some((choice) => memberOf(schema, choice) !== undefined);

/** Whether the schema says which members an object holds, so that a path below it can be judged. */
const namesMembers = (schema: Json | undefined): boolean => {
  const others = memberOf(schema, "additionalProperties");
  const isClosed = others === undefined || typeof others === "boolean";
  return sizeOf(memberOf(schema, "properties")) > 0 && isClosed && !hasChoice(schema);
};

const isPlainValue = (schema: Json | undefined): boolean =>
  isValue(schema) && !hasType(schema, SchemaType.object) && !hasChoice(schema);

const shapeOf = (resolvedOf: Resolver, given: Json | undefined, depth: number): Shape => {
  const schema = resolvedOf(given);
  if (depth === 0 || !isObject(schema)) {
    return OPEN;
  }
  if (hasType(schema, SchemaType.array)) {
    return [rowShapeOf(resolvedOf, resolvedOf(memberOf(schema, "items")), depth - 1)];
  }
  if (namesMembers(schema)) {
    const members = membersOf(memberOf(schema, "properties"));
    return Object.fromEntries(
      members.map(([name, member]) => [name, shapeOf(resolvedOf, member, depth - 1)]),
    );
  }
  // Which kind of value it is does not matter to a path: nothing lies below any of them.
  return isPlainValue(schema) ? Kind.text : OPEN;
};

/** A row that is no object stands under the name "value", as the build reads it. */
const rowShapeOf = (resolvedOf: Resolver, row: Json | undefined, depth: number): Shape => {
  const shape = shapeOf(resolvedOf, row, depth);
  return isValue(row) || hasType(row, SchemaType.array) ? { value: shape } : shape;
};

const isCertain = (resolvedOf: Resolver, given: Json | undefined, depth: number): boolean => {
  const schema = resolvedOf(given);
  if (depth === 0 || !isObject(schema) || hasChoice(schema)) {
    return false;
  }
  if (hasType(schema, SchemaType.array)) {
    return isCertain(resolvedOf, memberOf(schema, "items"), depth - 1);
  }
  if (namesMembers(schema)) {
    const members = membersOf(memberOf(schema, "properties"));
    return members.every(([, member]) => isCertain(resolvedOf, member, depth - 1));
  }
  return isPlainValue(schema);
};

const completedOf = (resolvedOf: Resolver, value: Json, given: Json | undefined, depth: number): Json => {
  const schema = resolvedOf(given);
  if (depth === 0 || !isObject(schema)) {
    return value;
  }
  if (isList(value)) {
    return value.map((row) => completedOf(resolvedOf, row, memberOf(schema, "items"), depth - 1));
  }
  return isObject(value) ? completedObjectOf(resolvedOf, value, schema, depth) : value;
};

const completedObjectOf = (
  resolvedOf: Resolver,
  value: JsonObject,
  schema: Json | undefined,
  depth: number,
): JsonObject => {
  const completedMemberOf = ([name, member]: readonly [string, Json]): readonly [string, Json] => {
    const held = memberOf(value, name) ?? absentOf(resolvedOf(member));
    return [name, completedOf(resolvedOf, held, member, depth - 1)];
  };
  const members = membersOf(memberOf(schema, "properties")).map(completedMemberOf);
  return { ...value, ...Object.fromEntries(members) };
};

const absentOf = (schema: Json | undefined): Json => {
  if (hasType(schema, SchemaType.array)) {
    return [];
  }
  return namesMembers(schema) ? {} : null;
};

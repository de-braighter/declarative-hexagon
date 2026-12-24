import { Kind, type Type } from "./type.ts";

const isSameList = (left: readonly string[], right: readonly string[]): boolean =>
  left.length === right.length && left.every((item, position) => item === right[position]);

const isSameSet = (left: ReadonlySet<string>, right: ReadonlySet<string>): boolean =>
  left.size === right.size && [...left].every((item) => right.has(item));

function haveSameFieldTypes(left: ReadonlyMap<string, Type>, right: ReadonlyMap<string, Type>): boolean {
  if (left.size !== right.size) {
    return false;
  }
  return [...left].every(([name, field]) => {
    const other = right.get(name);
    return other !== undefined && areEqualTypes(field, other);
  });
}

const haveSameItems = (left: Type | null, right: Type | null): boolean =>
  left === null || right === null ? left === right : areEqualTypes(left, right);

/** Whether two types are equal in every member, as Java's record equality compares them. */
export function areEqualTypes(left: Type, right: Type): boolean {
  return (
    left.kind === right.kind &&
    left.nullable === right.nullable &&
    left.minimum === right.minimum &&
    left.maximum === right.maximum &&
    left.minLength === right.minLength &&
    left.maxLength === right.maxLength &&
    left.additionalProperties === right.additionalProperties &&
    left.streamable === right.streamable &&
    isSameList(left.choices, right.choices) &&
    isSameSet(left.required, right.required) &&
    haveSameFieldTypes(left.fields, right.fields) &&
    haveSameItems(left.item, right.item)
  );
}

function branchFieldsOf(first: Type, second: Type): Map<string, Type> {
  const fields = new Map<string, Type>();
  for (const [name, field] of first.fields) {
    const other = second.fields.get(name);
    fields.set(name, other === undefined ? field : branchTypeOf(field, other));
  }
  return fields;
}

function branchChoicesOf(first: Type, second: Type): readonly string[] {
  if (first.choices.length === 0 || second.choices.length === 0) {
    return [];
  }
  return [...new Set([...first.choices, ...second.choices])];
}

const branchItemOf = (kind: Kind, first: Type, second: Type): Type | null =>
  kind === Kind.array && first.item !== null && second.item !== null
    ? branchTypeOf(first.item, second.item)
    : null;

/** The static type of a conditional, which admits the shapes of either branch. */
export function branchTypeOf(first: Type, second: Type): Type {
  if (areEqualTypes(first, second)) {
    return first;
  }
  const kind = first.kind === second.kind ? first.kind : Kind.number;
  return {
    kind,
    nullable: first.nullable || second.nullable,
    fields: branchFieldsOf(first, second),
    required: new Set([...first.required].filter((name) => second.required.has(name))),
    item: branchItemOf(kind, first, second),
    choices: branchChoicesOf(first, second),
    minimum: null,
    maximum: null,
    minLength: null,
    maxLength: null,
    additionalProperties: first.additionalProperties || second.additionalProperties,
    streamable: false,
  };
}

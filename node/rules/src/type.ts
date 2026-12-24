import { require } from "./invalid.ts";
import { Rational } from "./rational.ts";
import { booleanOf, isList, listOf, rationalOf, recordOf, textOf, type Value } from "./value.ts";

/** The shapes of a value. */
export const Kind = {
  integer: "integer",
  number: "number",
  boolean: "boolean",
  string: "string",
  array: "array",
  object: "object",
} as const;
export type Kind = (typeof Kind)[keyof typeof Kind];

/** A value shape and the constraints of its declared contract, as Java's Kernel.Type holds them. */
export interface Type {
  readonly kind: Kind;
  readonly nullable: boolean;
  readonly fields: ReadonlyMap<string, Type>;
  readonly required: ReadonlySet<string>;
  readonly item: Type | null;
  readonly choices: readonly string[];
  readonly minimum: string | null;
  readonly maximum: string | null;
  readonly minLength: number | null;
  readonly maxLength: number | null;
  readonly additionalProperties: boolean;
  readonly streamable: boolean;
}

const UNCONSTRAINED: Omit<Type, "kind"> = {
  nullable: false,
  fields: new Map(),
  required: new Set(),
  item: null,
  choices: [],
  minimum: null,
  maximum: null,
  minLength: null,
  maxLength: null,
  additionalProperties: true,
  streamable: false,
};

export const scalarType = (kind: Kind): Type => ({ ...UNCONSTRAINED, kind });

export const enumerationType = (choices: readonly string[]): Type => ({
  ...UNCONSTRAINED,
  kind: Kind.string,
  choices,
});

export const recordType = (fields: ReadonlyMap<string, Type>): Type => ({
  ...UNCONSTRAINED,
  kind: Kind.object,
  fields,
  required: new Set(fields.keys()),
  additionalProperties: false,
});

export const isNumeric = (type: Type): boolean => type.kind === Kind.number || type.kind === Kind.integer;

export const isScalar = (type: Type): boolean =>
  isNumeric(type) || type.kind === Kind.string || type.kind === Kind.boolean;

const haveSameFields = (type: Type, other: Type): boolean =>
  type.fields.size === other.fields.size &&
  [...type.fields].every(([name, field]) => {
    const otherField = other.fields.get(name);
    return otherField !== undefined && hasSameShape(field, otherField);
  });

/** Whether two types admit values of one shape: integers and numbers are one shape. */
export function hasSameShape(type: Type, other: Type | null): boolean {
  if (other === null) {
    return false;
  }
  if (isNumeric(type) && isNumeric(other)) {
    return true;
  }
  if (type.kind !== other.kind) {
    return false;
  }
  if (type.kind === Kind.array) {
    return type.item !== null && hasSameShape(type.item, other.item);
  }
  return type.kind !== Kind.object || haveSameFields(type, other);
}

function validateNumber(type: Type, value: Value): void {
  const number = rationalOf(value);
  require(type.kind !== Kind.integer || number.isInteger(), "expected integer");
  require(type.minimum === null || number.compare(Rational.parse(type.minimum)) >= 0, "number below minimum");
  require(type.maximum === null || number.compare(Rational.parse(type.maximum)) <= 0, "number above maximum");
}

function validateText(type: Type, value: Value): void {
  const text = textOf(value);
  require(type.choices.length === 0 ||
    type.choices.includes(text), `expected one of [${type.choices.join(", ")}]`);
  const length = [...text].length;
  require(type.minLength === null || length >= type.minLength, "string below minLength");
  require(type.maxLength === null || length <= type.maxLength, "string above maxLength");
}

function validateRecord(type: Type, value: Value): void {
  const record = recordOf(value);
  require([...type.required].every((name) => record.has(name)), "missing required field");
  require(type.additionalProperties ||
    [...record.keys()].every((name) => type.fields.has(name)), "unexpected field");
  for (const [name, field] of type.fields) {
    const item = record.get(name);
    if (item !== undefined) {
      validate(field, item);
    }
  }
}

function validateList(type: Type, value: Value): void {
  require(isList(value), "expected array");
  for (const item of listOf(value)) {
    validate(type.item ?? scalarType(Kind.object), item);
  }
}

/** Refuses a value that the type does not admit. */
export function validate(type: Type, value: Value): void {
  if (value === null) {
    require(type.nullable, `expected ${type.kind}`);
    return;
  }
  const validators: Record<Kind, (type: Type, value: Value) => void> = {
    integer: validateNumber,
    number: validateNumber,
    boolean: (_type, item) => void booleanOf(item),
    string: validateText,
    array: validateList,
    object: validateRecord,
  };
  validators[type.kind](type, value);
}

import { type Data, mappingIn, sequenceIn, textIn } from "./document.ts";
import { require } from "./invalid.ts";
import { Rational } from "./rational.ts";
import { Kind, scalarType, type Type } from "./type.ts";

/** The keywords of a schema that say nothing a rule reads, so every shape admits them. */
const ANNOTATIONS: ReadonlySet<string> = new Set([
  "description",
  "title",
  "$comment",
  "example",
  "examples",
  "default",
  "readOnly",
  "writeOnly",
  "deprecated",
  "format",
]);

const KINDS: ReadonlyMap<string, Kind> = new Map(Object.values(Kind).map((kind) => [kind, kind]));
const LENGTH = /^[+-]?[0-9]+$/;
const MAX_LENGTH = 2 ** 31 - 1;

/** Resolves a local reference `#/...` of the document that a schema stands in. */
export type Resolve = (reference: string) => Type;

export function checkKeys(schema: ReadonlyMap<string, Data>, supported: readonly string[]): void {
  for (const key of schema.keys()) {
    require(ANNOTATIONS.has(key) || supported.includes(key), `unsupported schema keyword '${key}'`);
  }
}

export function labelsOf(data: Data | undefined, where: string): readonly string[] {
  const choices: string[] = [];
  for (const choice of sequenceIn(data, where)) {
    const label = textIn(choice, where);
    require(!choices.includes(label), `duplicate enumeration label '${label}'`);
    choices.push(label);
  }
  require(choices.length > 0, "empty enumeration");
  return choices;
}

/** A numeric bound, in the grammar of a number of a fact, so it is refused at compile and never later. */
function boundOf(schema: ReadonlyMap<string, Data>, key: string): string | null {
  if (!schema.has(key)) {
    return null;
  }
  const value = textIn(schema.get(key), key);
  Rational.parse(value);
  return value;
}

/** A length: decimal digits of ASCII with an optional sign, within the range of a Java int. */
function lengthOf(schema: ReadonlyMap<string, Data>, key: string): number | null {
  if (!schema.has(key)) {
    return null;
  }
  const value = textIn(schema.get(key), key);
  const length = LENGTH.test(value) ? Number(value) : Number.NaN;
  require(Math.abs(length) <= MAX_LENGTH, `invalid ${key} '${value}'`);
  require(length >= 0, `negative ${key}`);
  return length === 0 ? 0 : length;
}

function kindOf(name: string): Kind {
  const kind = KINDS.get(name);
  require(kind !== undefined, `unknown type '${name}'`);
  return kind;
}

/** The kind a schema declares, and whether it admits null by a union with `null`. */
function declaredOf(schema: ReadonlyMap<string, Data>): [Kind, boolean] {
  const declared = schema.get("type");
  if (!Array.isArray(declared)) {
    return [kindOf(textIn(declared, "type")), false];
  }
  const types = sequenceIn(declared, "type");
  require(types.length === 2 && types.includes("null"), "unsupported union");
  return [kindOf(textIn(types[types[0] === "null" ? 1 : 0], "type")), true];
}

function arrayOf(schema: ReadonlyMap<string, Data>, nullable: boolean, resolve: Resolve): Type {
  checkKeys(schema, ["type", "items"]);
  const item = shapeOf(mappingIn(schema.get("items"), "items"), resolve);
  const isBare = schema.size === 2 && schema.has("type") && schema.has("items");
  return { ...scalarType(Kind.array), nullable, item, streamable: isBare && !nullable };
}

function requiredOf(
  schema: ReadonlyMap<string, Data>,
  fields: ReadonlyMap<string, Type>,
): ReadonlySet<string> {
  const required = new Set<string>();
  if (!schema.has("required")) {
    return required;
  }
  for (const entry of sequenceIn(schema.get("required"), "required")) {
    const field = textIn(entry, "required property");
    require(fields.has(field), `unknown required field '${field}'`);
    require(!required.has(field), `duplicate required field '${field}'`);
    required.add(field);
  }
  return required;
}

function objectOf(schema: ReadonlyMap<string, Data>, nullable: boolean, resolve: Resolve): Type {
  checkKeys(schema, ["type", "properties", "required", "additionalProperties"]);
  const fields = new Map<string, Type>();
  for (const [field, value] of mappingIn(schema.get("properties"), "properties")) {
    fields.set(field, shapeOf(mappingIn(value, field), resolve));
  }
  const required = requiredOf(schema, fields);
  const additional = textIn(schema.get("additionalProperties") ?? "true", "additionalProperties");
  require(additional === "true" || additional === "false", "unsupported additionalProperties");
  return {
    ...scalarType(Kind.object),
    nullable,
    fields,
    required,
    additionalProperties: additional === "true",
  };
}

function textTypeOf(schema: ReadonlyMap<string, Data>, nullable: boolean): Type {
  checkKeys(schema, ["type", "enum", "minLength", "maxLength"]);
  const choices = schema.has("enum") ? labelsOf(schema.get("enum"), "enum") : [];
  const minLength = lengthOf(schema, "minLength");
  const maxLength = lengthOf(schema, "maxLength");
  return { ...scalarType(Kind.string), nullable, choices, minLength, maxLength };
}

function numberTypeOf(schema: ReadonlyMap<string, Data>, kind: Kind, nullable: boolean): Type {
  checkKeys(schema, ["type", "minimum", "maximum"]);
  const minimum = boundOf(schema, "minimum");
  const maximum = boundOf(schema, "maximum");
  return { ...scalarType(kind), nullable, minimum, maximum };
}

/** The type of one schema of the supported subset of OpenAPI 3.1, as Java's RuleTypes reads it. */
export function shapeOf(schema: ReadonlyMap<string, Data>, resolve: Resolve): Type {
  if (schema.has("$ref")) {
    checkKeys(schema, ["$ref"]);
    const reference = textIn(schema.get("$ref"), "$ref");
    require(reference.startsWith("#"), "only local schema references are supported");
    return resolve(reference.slice(1));
  }
  const [kind, nullable] = declaredOf(schema);
  if (kind === Kind.array) {
    return arrayOf(schema, nullable, resolve);
  }
  if (kind === Kind.object) {
    return objectOf(schema, nullable, resolve);
  }
  if (kind === Kind.string) {
    return textTypeOf(schema, nullable);
  }
  if (kind === Kind.boolean) {
    checkKeys(schema, ["type"]);
    return { ...scalarType(kind), nullable };
  }
  return numberTypeOf(schema, kind, nullable);
}

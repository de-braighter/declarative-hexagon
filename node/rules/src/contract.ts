import { type Data, textIn } from "./document.ts";
import { require } from "./invalid.ts";
import { KINDS, labelsOf } from "./schema-shape.ts";
import { enumerationType, Kind, scalarType, type Type } from "./type.ts";

/** Resolves a schema reference such as `shop#/components/schemas/Article`; `schemaTypesOf` offers one. */
export type SchemaTypes = (reference: string) => Type;

export const noSchemas: SchemaTypes = (reference) => {
  require(false, `unknown schema reference '${reference}'`);
};

/** The type that an input or a `returns` declares: a scalar, an enumeration or a schema reference. */
export function contractOf(data: Data, schemas: SchemaTypes): Type {
  if (Array.isArray(data)) {
    return enumerationType(labelsOf(data, "enumeration"));
  }
  const name = textIn(data, "type");
  if (name.includes("#")) {
    return schemas(name);
  }
  const kind = KINDS.get(name);
  require(kind !== undefined, `unknown type '${name}'`);
  require(kind !== Kind.array && kind !== Kind.object, "use a schema reference for a collection or record");
  return scalarType(kind);
}

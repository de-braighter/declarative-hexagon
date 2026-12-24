import { type Data, sequenceIn, textIn } from "./document.ts";
import { require } from "./invalid.ts";
import { enumerationType, Kind, scalarType, type Type } from "./type.ts";

/** Resolves a schema reference such as `shop#/components/schemas/Article`; none is offered yet. */
export type SchemaTypes = (reference: string) => Type;

export const noSchemas: SchemaTypes = (reference) => {
  require(false, `unknown schema reference '${reference}'`);
};

const KINDS: ReadonlyMap<string, Kind> = new Map(Object.values(Kind).map((kind) => [kind, kind]));

function labelsOf(data: Data): readonly string[] {
  const choices: string[] = [];
  for (const choice of sequenceIn(data, "enumeration")) {
    const label = textIn(choice, "enumeration");
    require(!choices.includes(label), `duplicate enumeration label '${label}'`);
    choices.push(label);
  }
  require(choices.length > 0, "empty enumeration");
  return choices;
}

/** The type that an input or a `returns` declares: a scalar, an enumeration or a schema reference. */
export function contractOf(data: Data, schemas: SchemaTypes): Type {
  if (Array.isArray(data)) {
    return enumerationType(labelsOf(data));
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

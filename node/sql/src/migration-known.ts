import { isList, isObject, type Json, type Resource, typeOf } from "@de-braighter/hexagon-core";
import { isNested, textAt } from "./migration-values.ts";

/**
 * What is known of a column at some time, as the Java build's Migrations.Known holds it.
 * @param type of the contract, or undefined if nobody knows it any more
 * @param texts the texts that may stand there, or undefined for any
 * @param isNeeded whether a row without a value would stop the application
 */
export interface Known {
  readonly type?: string;
  readonly texts?: ReadonlySet<string>;
  readonly isNeeded: boolean;
}

export const NOTHING: Known = { isNeeded: false };

export const knownTablesOf = (resources: readonly Resource[]): Map<string, Map<string, Known>> => {
  const tables = new Map<string, Map<string, Known>>();
  for (const resource of resources) {
    const columns = tables.get(resource.table) ?? new Map<string, Known>();
    tables.set(resource.table, columns);
    for (const [property, schema] of resource.properties) {
      const column = resource.columns.get(property) ?? property;
      const known = knownOf(resource, property, schema);
      const earlier = columns.get(column);
      columns.set(column, earlier === undefined ? known : bothOf(earlier, known));
    }
  }
  return tables;
};

const knownOf = (resource: Resource, property: string, schema: Json): Known => {
  const type = typeOf(schema);
  const enumeration = memberAt(schema, "enum");
  const texts =
    enumeration !== undefined && !isNested(type)
      ? new Set((isList(enumeration) ? enumeration : []).map(textOfElementIn(enumeration)))
      : undefined;
  const required = memberAt(resource.schema, "required");
  const isRequired = isList(required) && required.some((name) => name === property);
  const isNeeded = isRequired && memberAt(schema, "default") === undefined && !isMaybeNothing(schema);
  return { type, ...(texts === undefined ? {} : { texts }), isNeeded };
};

const memberAt = (schema: Json, name: string): Json | undefined =>
  isObject(schema) ? schema[name] : undefined;

/** Only a list of types names null, as Java walks the elements of the keyword. */
const isMaybeNothing = (schema: Json): boolean => {
  const types = memberAt(schema, "type");
  const enumeration = memberAt(schema, "enum");
  const isTypeNull = isList(types) && types.some((type) => type === "null");
  const isWordNull =
    enumeration === undefined || (isList(enumeration) && enumeration.some((one) => one === null));
  return isTypeNull && isWordNull;
};

/** When two resources share a column. */
export const bothOf = (one: Known, other: Known): Known => {
  const texts =
    one.texts === undefined || other.texts === undefined
      ? undefined
      : new Set([...one.texts, ...other.texts]);
  return {
    ...(one.type === undefined ? {} : { type: one.type }),
    ...(texts === undefined ? {} : { texts }),
    isNeeded: one.isNeeded || other.isNeeded,
  };
};

/** Before these texts were replaced they could stand there too. */
export const beforeOf = (known: Known, replaced: Iterable<string>): Known =>
  known.texts === undefined ? known : { ...known, texts: new Set([...known.texts, ...replaced]) };

const textOfElementIn =
  (list: Json) =>
  (element: Json, position: number): string =>
    textAt(isList(list) ? list : [], String(position), element);

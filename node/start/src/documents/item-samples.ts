import {
  elementTextsOf,
  isList,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  SchemaType,
  textAt,
  textOf,
} from "@de-braighter/hexagon-core";
import type { Trials } from "@de-braighter/hexagon-documents";
import { hasType, type ItemSchema, type Resolver } from "./item-schema.ts";

/** A schema that names itself is followed this deep. */
const DEEPEST = 8;
const DAY = "2026-01-31";
const TEXT = "Text";

/** What a sample is made of: every property with a row in every list, or only what the contract requires. */
interface Sampling {
  readonly resolvedOf: Resolver;
  readonly holdsAll: boolean;
}

/** Two items that the contract allows, to try a definition with, as Java's ItemSchema makes them. */
export const samplesOf = (item: JsonObject, { resolvedOf, completed }: ItemSchema): Trials => ({
  full: objectOf({ resolvedOf, holdsAll: true }, resolvedOf(item), DEEPEST),
  least: completed(objectOf({ resolvedOf, holdsAll: false }, resolvedOf(item), DEEPEST)),
});

const objectOf = (sampling: Sampling, schema: Json | undefined, depth: number): JsonObject => {
  const required = new Set(elementTextsOf(memberOf(schema, "required")));
  const members = membersOf(memberOf(schema, "properties"))
    .map(([name, member]) => [name, sampling.resolvedOf(member)] as const)
    .filter(
      ([name, member]) => sampling.holdsAll || (required.has(name) && !hasType(member, SchemaType.null)),
    );
  return Object.fromEntries(members.map(([name, member]) => [name, sampleOf(sampling, member, depth - 1)]));
};

const sampleOf = (sampling: Sampling, schema: Json | undefined, depth: number): Json => {
  const constant = constantOf(schema);
  if (constant !== undefined) {
    return constant;
  }
  if (hasType(schema, SchemaType.array)) {
    const row = sampling.resolvedOf(memberOf(schema, "items"));
    return sampling.holdsAll && depth > 0 ? [sampleOf(sampling, row, depth - 1)] : [];
  }
  if (hasType(schema, SchemaType.boolean)) {
    return true;
  }
  if (hasType(schema, SchemaType.integer) || hasType(schema, SchemaType.number)) {
    const minimum = memberOf(schema, "minimum");
    return Math.max(1, typeof minimum === "number" ? minimum : 1);
  }
  if (hasType(schema, SchemaType.string)) {
    return textAt(schema, "format").startsWith("date") ? DAY : TEXT;
  }
  return depth > 0 ? objectOf(sampling, schema, depth) : {};
};

/** The one value that the schema allows, or the first one that it lists. */
const constantOf = (schema: Json | undefined): Json | undefined => {
  const values = memberOf(schema, "enum");
  const value = memberOf(schema, "const") ?? (isList(values) ? values[0] : undefined);
  if (value === undefined || typeof value === "number" || typeof value === "boolean") {
    return value;
  }
  return textOf(value);
};

import { isList, type Json, memberOf, textOf } from "./json.ts";

/** The types of JSON Schema. */
export const SchemaType = {
  string: "string",
  integer: "integer",
  number: "number",
  boolean: "boolean",
  object: "object",
  array: "array",
  null: "null",
} as const;
export type SchemaType = (typeof SchemaType)[keyof typeof SchemaType];

/** The type of a property. A nullable type such as [string, "null"] counts as string. */
export const typeOf = (schema: Json | undefined): string => {
  const type = memberOf(schema, "type");
  if (isList(type)) {
    const candidate = type.find((one) => textOf(one) !== SchemaType.null);
    return candidate === undefined ? "" : textOf(candidate);
  }
  return textOf(type);
};

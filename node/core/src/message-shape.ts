import { elementTextsOf, isTrueAt, type Json, memberOf, membersOf, textAt } from "./json.ts";
import { typeOf } from "./schema-type.ts";

/** The fields of a message, as far as two contracts are compared. */
export interface MessageShape {
  /** The type of every field by its name, with its format, such as string or string:date. */
  readonly types: ReadonlyMap<string, string>;
  /** The fields a sender has to give. A field the application fills itself is not among them. */
  readonly required: ReadonlySet<string>;
}

export const messageShapeOf = (payload: Json): MessageShape => {
  const properties = memberOf(payload, "properties");
  return {
    types: new Map(membersOf(properties).map(([name, schema]) => [name, typeWithFormatOf(schema)])),
    required: new Set(
      elementTextsOf(memberOf(payload, "required")).filter(
        (name) => !isTrueAt(memberOf(properties, name), "readOnly"),
      ),
    ),
  };
};

const typeWithFormatOf = (schema: Json): string => {
  const format = textAt(schema, "format");
  return format === "" ? typeOf(schema) : `${typeOf(schema)}:${format}`;
};

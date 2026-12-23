import { isList, type Json, memberOf, textOf } from "./json.ts";

/** The type of a property. A nullable type such as [string, "null"] counts as string. */
export const typeOf = (schema: Json | undefined): string => {
  const type = memberOf(schema, "type");
  if (isList(type)) {
    const candidate = type.find((one) => textOf(one) !== "null");
    return candidate === undefined ? "" : textOf(candidate);
  }
  return textOf(type);
};

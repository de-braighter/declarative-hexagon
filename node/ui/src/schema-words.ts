import { isDecimalAt, type Json, SchemaType } from "@de-braighter/hexagon-core";

/** The controls that networknt's legacy paths write as escapes, in its order. */
const PATH_ESCAPES: readonly (readonly [string, string])[] = [
  ["\n", "\\n"],
  ["\t", "\\t"],
  ["\r", "\\r"],
  ["\b", "\\b"],
  ["\f", "\\f"],
];

/** The path of a member, as networknt's legacy path writes it: $.pages./claims. */
export const pathAt = (path: string, name: string): string =>
  `${path}.${PATH_ESCAPES.reduce((text, [control, written]) => text.replaceAll(control, written), name)}`;

export const pathOfItem = (path: string, position: number): string => `${path}[${position}]`;

/** The type of a value as networknt names it: a value written as a decimal is a number even where it is whole. */
export const typeNameOf = (value: Json, isDecimal: boolean): string => {
  if (Array.isArray(value)) {
    return SchemaType.array;
  }
  if (value === null) {
    return SchemaType.null;
  }
  if (typeof value === "number") {
    return isDecimal || !Number.isInteger(value) ? SchemaType.number : SchemaType.integer;
  }
  return typeof value === "object" ? SchemaType.object : typeof value;
};

/** Whether the member of a holder is written as a decimal, so that 1.0 is a number and not an integer. */
export const isDecimalMember = (holder: Json, key: string | number): boolean => isDecimalAt(holder, key);

import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  type Resource,
  SchemaType,
  typeOf,
} from "@de-braighter/hexagon-core";
import { jsonOfText, jsonStringOf, numberTextAt, textOfJson } from "@de-braighter/hexagon-flow";

/** What a statement binds for a value: a text, which PostgreSQL reads as the type of its column, or a boolean. */
export type SqlValue = string | boolean | null;

/** A row as the driver of Node.js answers it: numbers as their text, since numeric and bigint keep every digit. */
export type Row = Readonly<Record<string, unknown>>;

/**
 * The value at a key of its holder as the Java build binds it: a list or an object as its one text, a number as all
 * its digits, everything else as it is. An absent value and null are the same thing to a column.
 */
export const sqlValueAt = (holder: JsonObject, key: string): SqlValue => {
  const value = holder[key];
  if (value === undefined || value === null) {
    return null;
  }
  if (typeof value === "number") {
    return numberTextAt(holder, key, value);
  }
  return isList(value) || isObject(value) ? nestedTextOf(value) : value;
};

/** The one text of a list or an object. What was read once is written the same way ever after: 3500.0 and 3500 are one number. */
export const nestedTextOf = (value: Json): string => textOfJson(jsonOfText(textOfJson(value)));

/** The item of a row: its properties in the order of the columns, and none for an empty column. */
export const itemOfRow = (resource: Resource, row: Row): JsonObject => {
  const members: string[] = [];
  for (const [property, column] of resource.columns) {
    const text = memberTextOf(row[column], typeOf(resource.properties.get(property) ?? null));
    if (text !== undefined) {
      members.push(`${jsonStringOf(property)}:${text}`);
    }
  }
  // A number of a column is read without Jackson's bounds, as the driver of Java gives a BigDecimal of any length.
  const item = jsonOfText(`{${members.join(",")}}`, false);
  if (!isObject(item)) {
    throw new Error("An item is an object");
  }
  return item;
};

/** The JSON text of a value of a column, or undefined for an empty one. */
const memberTextOf = (value: unknown, type: string): string | undefined => {
  if (value === null || value === undefined) {
    return undefined;
  }
  if (typeof value === "boolean") {
    return String(value);
  }
  if (typeof value !== "string") {
    throw new Error(`A column gave a value of the kind ${typeof value}`);
  }
  if (type === SchemaType.integer || type === SchemaType.number) {
    return value;
  }
  return type === SchemaType.array || type === SchemaType.object
    ? nestedValueTextOf(value)
    : jsonStringOf(value);
};

/** What a text stands for. A text that nobody has written as a list or an object stays a text, which no contract of a list accepts. */
const nestedValueTextOf = (text: string): string => {
  try {
    return textOfJson(jsonOfText(text));
  } catch {
    return jsonStringOf(text);
  }
};

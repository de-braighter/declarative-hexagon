import {
  isDecimalAt,
  isList,
  isObject,
  type Json,
  type JsonObject,
  SchemaType,
} from "@de-braighter/hexagon-core";
import { numberTextAt } from "@de-braighter/hexagon-flow";
import type { Place } from "./migration-place.ts";
import { nestedTextOf, type SqlValue } from "./values.ts";

/**
 * A value of a fill of the migrations, read once where it stands in its entry, so that a decimal keeps what the file
 * wrote: its type of the contract, its words as a problem shows them, its text as Jackson's asText gives it, and
 * what a statement binds for it, as the Java build's Sql.value does.
 */
export interface Fill {
  readonly place: Place;
  readonly value: Json;
  readonly type: string;
  readonly shown: string;
  readonly text: string;
  readonly bound: SqlValue;
}

export const fillOf = (place: Place, holder: JsonObject, key: string, value: Json): Fill => {
  const type = typeAt(holder, key, value);
  const text = textAt(holder, key, value);
  const bound = type === SchemaType.array || type === SchemaType.object ? nestedTextOf(value) : text;
  return {
    place,
    value,
    type,
    shown: isNested(type) ? nestedTextOf(value) : text,
    text,
    bound: type === SchemaType.boolean ? value === true : bound,
  };
};

/** The type of the contract for a value of the file, as Migrations.type gives it: 2.0 is a number. */
const typeAt = (holder: JsonObject, key: string, value: Json): string => {
  if (isList(value)) {
    return SchemaType.array;
  }
  if (isObject(value)) {
    return SchemaType.object;
  }
  if (typeof value === "boolean") {
    return SchemaType.boolean;
  }
  if (typeof value === "number") {
    return Number.isInteger(value) && !isDecimalAt(holder, key) ? SchemaType.integer : SchemaType.number;
  }
  return SchemaType.string;
};

/** Jackson's asText of a value where it stands: a number as all its digits. */
export const textAt = (holder: object, key: string, value: Json): string =>
  typeof value === "number" ? numberTextAt(holder, key, value) : asTextOf(value);

/** Jackson's asText: a text as itself, a list or an object as nothing, anything else as written. */
export const asTextOf = (value: Json): string => {
  if (typeof value === "string") {
    return value;
  }
  if (isList(value) || isObject(value)) {
    return "";
  }
  return String(value);
};

export const isNested = (type: string): boolean => type === SchemaType.array || type === SchemaType.object;

/** A whole number is a number too. */
export const isTypeFitting = (type: string, column: string): boolean =>
  type === column || (type === SchemaType.integer && column === SchemaType.number);

/** Whether a value of the type is bound as a decimal, as the Java build binds a BigDecimal. */
export const isNumberType = (type: string): boolean =>
  type === SchemaType.integer || type === SchemaType.number;

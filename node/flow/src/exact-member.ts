import { type Json, type JsonObject, noteWritten, withMember, writtenOf } from "@de-braighter/hexagon-core";
import { carryIntegerTexts, integerTextAt, noteIntegerText } from "./integer-texts.ts";

/** Where a value was taken from, so that a decimal keeps the digits it was written with. */
export interface Origin {
  readonly holder: object;
  readonly key: string;
}

/**
 * A copy of the item with one member set, at its place or else at the end, as Jackson's set does. A number keeps
 * the decimal text it has at its origin; an item's old text of that member is dropped with its old value.
 */
export const withExactMember = (item: JsonObject, name: string, value: Json, origin?: Origin): JsonObject => {
  const changed = withMember(item, name, value);
  const written = writtenOf(changed);
  const decimalTexts = new Map(written.decimalTexts);
  decimalTexts.delete(name);
  const text = origin === undefined ? undefined : writtenOf(origin.holder).decimalTexts.get(origin.key);
  if (typeof value === "number" && text !== undefined) {
    decimalTexts.set(name, text);
  }
  noteWritten(changed, { names: written.names, decimalTexts });
  carryIntegerTexts(
    item,
    changed,
    Object.keys(changed).filter((one) => one !== name),
  );
  const integerText = origin === undefined ? undefined : integerTextAt(origin.holder, origin.key);
  if (typeof value === "number" && integerText !== undefined) {
    noteIntegerText(changed, name, integerText);
  }
  return changed;
};

/** A copy of the item without the member, as Jackson's remove does. */
export const withoutMember = (item: JsonObject, name: string): JsonObject => {
  const written = writtenOf(item);
  const copy: Record<string, Json> = {};
  const names = (written.names.length > 0 ? written.names : Object.keys(item)).filter((one) => one !== name);
  for (const one of names) {
    Object.defineProperty(copy, one, {
      value: item[one] ?? null,
      enumerable: true,
      writable: true,
      configurable: true,
    });
  }
  const decimalTexts = new Map([...written.decimalTexts].filter(([one]) => one !== name));
  noteWritten(copy, { names, decimalTexts });
  carryIntegerTexts(item, copy, names);
  return copy;
};

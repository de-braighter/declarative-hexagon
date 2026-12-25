import { integerTextAt, noteIntegerText } from "./integer-texts.ts";
import { isList, isObject, type Json, type JsonObject } from "./json.ts";
import { noteWritten, objectOfMembers, writtenOf } from "./written.ts";

/**
 * A value again as it stands now, after handwritten code may have changed it in place: the members it holds in
 * the order its file wrote them, then the ones added, in the order they were added. A text of a number that the
 * code changed is dropped, so the number is written as it is now.
 */
export const rereadOf = (value: Json): Json => {
  if (isList(value)) {
    return rereadListOf(value);
  }
  return isObject(value) ? rereadObjectOf(value) : value;
};

const rereadObjectOf = (object: JsonObject): JsonObject => {
  const { names } = writtenOf(object);
  const kept = names.filter((name) => Object.hasOwn(object, name));
  const added = Object.keys(object).filter((name) => !names.includes(name));
  const copy = objectOfMembers(
    [...kept, ...added].map((name) => [name, rereadOf(object[name] ?? null)] as const),
  );
  carryTexts(object, copy, [...kept, ...added]);
  return copy;
};

const rereadListOf = (list: readonly Json[]): readonly Json[] => {
  const copy = list.map(rereadOf);
  carryTexts(
    list,
    copy,
    copy.map((_element, position) => String(position)),
  );
  return copy;
};

/** The texts of the numbers that still hold the value they were read with. */
const carryTexts = (from: JsonObject | readonly Json[], to: object, keys: readonly string[]): void => {
  const decimalTexts = new Map<string, string>();
  for (const key of keys) {
    const value = Reflect.get(from, key);
    const decimalText = writtenOf(from).decimalTexts.get(key);
    if (decimalText !== undefined && Number(decimalText) === value) {
      decimalTexts.set(key, decimalText);
    }
    const integerText = integerTextAt(from, key);
    if (integerText !== undefined && Number(integerText) === value) {
      noteIntegerText(to, key, integerText);
    }
  }
  noteWritten(to, { names: writtenOf(to).names, decimalTexts });
};

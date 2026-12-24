import { carryIntegerTexts, forgetIntegerText } from "./integer-texts.ts";
import type { Json, JsonObject } from "./json.ts";

/**
 * What a file writes of an object or a list beyond its values, which a value of JavaScript loses: the order of
 * an object's names, since JavaScript puts names that look like integers first, and the members written as
 * decimals, with the text the Java build gives them, since 1.0 and 1 are one number here but not in Java.
 */
export interface Written {
  readonly names: readonly string[];
  /** The text of each decimal by the member's name, or by the element's position as a text. */
  readonly decimalTexts: ReadonlyMap<string, string>;
}

const writtenByValue = new WeakMap<object, Written>();

const NOTHING_WRITTEN: Written = { names: [], decimalTexts: new Map() };

export const noteWritten = (value: object, written: Written): void => {
  writtenByValue.set(value, written);
};

export const writtenOf = (value: object): Written => writtenByValue.get(value) ?? NOTHING_WRITTEN;

/**
 * An object of these members in their order. A name such as __proto__ becomes a member like any other, and the
 * order and the decimals of the object it was made from stay known.
 */
export const objectOfMembers = (
  members: readonly (readonly [string, Json])[],
  from?: JsonObject,
): JsonObject => {
  const object: Record<string, Json> = {};
  for (const [name, member] of members) {
    Object.defineProperty(object, name, {
      value: member,
      enumerable: true,
      writable: true,
      configurable: true,
    });
  }
  const numbers = new Set(members.filter(([, member]) => typeof member === "number").map(([name]) => name));
  const fromTexts = from === undefined ? [] : [...writtenOf(from).decimalTexts];
  const decimalTexts = new Map(fromTexts.filter(([name]) => numbers.has(name)));
  noteWritten(object, { names: members.map(([name]) => name), decimalTexts });
  if (from !== undefined) {
    const unchanged = members.filter(([name, member]) => numbers.has(name) && from[name] === member);
    carryIntegerTexts(
      from,
      object,
      unchanged.map(([name]) => name),
    );
  }
  return object;
};

/** A copy of an object with one member set, at its place or else at the end, keeping what its file writes. */
export const withMember = (object: JsonObject, name: string, value: Json): JsonObject => {
  const members = membersOfWritten(object);
  const isThere = members.some(([one]) => one === name);
  const changed = isThere
    ? members.map(([one, member]) => [one, one === name ? value : member] as const)
    : [...members, [name, value] as const];
  const copy = objectOfMembers(changed, object);
  forgetIntegerText(copy, name);
  return copy;
};

const membersOfWritten = (object: JsonObject): readonly (readonly [string, Json])[] => {
  const { names } = writtenOf(object);
  return names.length > 0
    ? names.map((name) => [name, object[name] ?? null] as const)
    : Object.entries(object);
};

/** A list of these elements that keeps the decimals of the list it was made from. */
export const listOfElements = (elements: readonly Json[], from: readonly Json[]): readonly Json[] => {
  noteWritten(elements, { names: [], decimalTexts: writtenOf(from).decimalTexts });
  carryIntegerTexts(
    from,
    elements,
    elements.map((_element, position) => String(position)),
  );
  return elements;
};

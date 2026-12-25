import { pairsAt } from "./gson-pairs.ts";
import { JavaNumber, javaDoubleTextOf } from "./java-text.ts";
import { isNextOf, type Reader, refuse, skipWhiteSpace, UnreadableJson } from "./json-reader.ts";

/**
 * JSON as Nimbus reads it, by Gson in its strict form with numbers as Long or Double: a member written twice or
 * anything after the value refuses the text. A number keeps its text as Java writes it.
 */
export { JavaNumber, UnreadableJson };
export type NimbusJson = string | boolean | null | JavaNumber | readonly NimbusJson[] | NimbusObject;
export type NimbusObject = ReadonlyMap<string, NimbusJson>;

const BYTE_ORDER_MARK = "\uFEFF";
const LONG_MAX = 9_223_372_036_854_775_807n;
const LONG_MIN = -9_223_372_036_854_775_808n;
const INTEGER = /^-?(0|[1-9]\d*)$/;
const NUMBER = /-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?/y;

/**
 * The object of a JSON text, as JSONObjectUtils.parse reads it; throws UnreadableJson otherwise. Gson reads a
 * map from a list of pairs too, such as [["a", 1]]. Where the text is null, Nimbus answers no object, and the
 * Java build refuses it as no object as well.
 */
export const nimbusObjectOf = (text: string): NimbusObject => {
  const value = wholeOf(text, objectOrPairsAt);
  if (!(value instanceof Map)) {
    throw new UnreadableJson("Invalid JSON object");
  }
  return value;
};

export const nimbusJsonOf = (text: string): NimbusJson => wholeOf(text, valueAt);

const wholeOf = (text: string, read: (reader: Reader) => NimbusJson): NimbusJson => {
  // Gson's JsonReader passes over a byte order mark at the very start.
  const reader = { text, place: text.startsWith(BYTE_ORDER_MARK) ? 1 : 0 };
  try {
    const value = read(reader);
    skipWhiteSpace(reader);
    if (reader.place !== text.length) {
      throw new UnreadableJson("Invalid JSON object");
    }
    return value;
  } catch (error) {
    if (error instanceof RangeError) {
      throw new UnreadableJson("Excessive JSON object and / or array nesting");
    }
    throw error;
  }
};

const LITERALS: ReadonlyMap<string, NimbusJson> = new Map<string, NimbusJson>([
  ["true", true],
  ["false", false],
  ["null", null],
]);

const valueAt = (reader: Reader): NimbusJson => {
  skipWhiteSpace(reader);
  const sign = reader.text[reader.place];
  if (sign === "{") {
    return objectAt(reader);
  }
  if (sign === "[") {
    return listAt(reader);
  }
  if (sign === '"') {
    return textAt(reader);
  }
  for (const [word, value] of LITERALS) {
    if (reader.text.startsWith(word, reader.place)) {
      reader.place += word.length;
      return value;
    }
  }
  return numberAt(reader);
};

const objectOrPairsAt = (reader: Reader): NimbusJson => {
  skipWhiteSpace(reader);
  return reader.text[reader.place] === "[" ? pairsAt(reader, valueAt) : valueAt(reader);
};

const objectAt = (reader: Reader): NimbusObject => {
  const members = new Map<string, NimbusJson>();
  reader.place += 1;
  skipWhiteSpace(reader);
  if (reader.text[reader.place] === "}") {
    reader.place += 1;
    return members;
  }
  do {
    addMember(reader, members);
  } while (isNextOf(reader, ",", "}"));
  return members;
};

const addMember = (reader: Reader, members: Map<string, NimbusJson>): void => {
  skipWhiteSpace(reader);
  const name = reader.text[reader.place] === '"' ? textAt(reader) : refuse();
  skipWhiteSpace(reader);
  if (reader.text[reader.place] !== ":" || members.has(name)) {
    refuse();
  }
  reader.place += 1;
  members.set(name, valueAt(reader));
};

const listAt = (reader: Reader): readonly NimbusJson[] => {
  const values: NimbusJson[] = [];
  reader.place += 1;
  skipWhiteSpace(reader);
  if (reader.text[reader.place] === "]") {
    reader.place += 1;
    return values;
  }
  do {
    values.push(valueAt(reader));
  } while (isNextOf(reader, ",", "]"));
  return values;
};

// biome-ignore lint/suspicious/noControlCharactersInRegex: JSON refuses a control sign that is not escaped.
const STRING = /"(?:[^"\\\u0000-\u001F]|\\(?:["\\/bfnrt]|u[0-9A-Fa-f]{4}))*"/y;

const textAt = (reader: Reader): string => {
  STRING.lastIndex = reader.place;
  const found = STRING.exec(reader.text) ?? refuse();
  reader.place = STRING.lastIndex;
  const text: unknown = JSON.parse(found[0]);
  return typeof text === "string" ? text : refuse();
};

const numberAt = (reader: Reader): JavaNumber => {
  NUMBER.lastIndex = reader.place;
  const found = NUMBER.exec(reader.text) ?? refuse();
  reader.place = NUMBER.lastIndex;
  return javaNumberOf(found[0]);
};

/** Gson's LONG_OR_DOUBLE: Long.parseLong where it can, else Double.parseDouble, which must be finite. */
const javaNumberOf = (text: string): JavaNumber => {
  if (INTEGER.test(text) && BigInt(text) <= LONG_MAX && BigInt(text) >= LONG_MIN) {
    return new JavaNumber(Number(text), BigInt(text).toString());
  }
  const value = Number(text);
  return Number.isFinite(value) ? new JavaNumber(value, javaDoubleTextOf(value)) : refuse();
};

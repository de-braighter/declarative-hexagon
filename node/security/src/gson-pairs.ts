import { JavaNumber } from "./java-text.ts";
import { isNextOf, type Reader, refuse, skipWhiteSpace } from "./json-reader.ts";
import type { NimbusJson, NimbusObject } from "./nimbus-json.ts";

/** Gson's MapTypeAdapter reads a list of pairs, each a key and a value, as the members of a map. */
export const pairsAt = (reader: Reader, valueAt: (reader: Reader) => NimbusJson): NimbusObject => {
  const members = new Map<string, NimbusJson>();
  reader.place += 1;
  skipWhiteSpace(reader);
  if (reader.text[reader.place] === "]") {
    reader.place += 1;
    return members;
  }
  do {
    addPair(reader, members, valueAt);
  } while (isNextOf(reader, ",", "]"));
  return members;
};

const addPair = (
  reader: Reader,
  members: Map<string, NimbusJson>,
  valueAt: (reader: Reader) => NimbusJson,
): void => {
  skipWhiteSpace(reader);
  if (reader.text[reader.place] !== "[") {
    refuse();
  }
  reader.place += 1;
  const name = keyAt(reader, valueAt);
  skipWhiteSpace(reader);
  if (reader.text[reader.place] !== "," || members.has(name)) {
    refuse();
  }
  reader.place += 1;
  members.set(name, valueAt(reader));
  skipWhiteSpace(reader);
  if (reader.text[reader.place] !== "]") {
    refuse();
  }
  reader.place += 1;
};

/** A key of a pair: a text, or a number or a truth as written, which Gson reads as a text. */
const keyAt = (reader: Reader, valueAt: (reader: Reader) => NimbusJson): string => {
  skipWhiteSpace(reader);
  const start = reader.place;
  const value = valueAt(reader);
  if (typeof value === "string") {
    return value;
  }
  if (typeof value === "boolean" || value instanceof JavaNumber) {
    return reader.text.slice(start, reader.place);
  }
  return refuse();
};

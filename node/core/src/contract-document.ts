import { type Json, memberOf, textOf, valueAt } from "./json.ts";

/** A contract being read, and the problems found in it so far. */
export interface ContractReading {
  readonly document: Json;
  readonly problems: string[];
}

/** What a reference inside the document stands for; anything else stays as it is. */
export const resolvedIn = (reading: ContractReading, value: Json | undefined): Json | undefined => {
  const reference = textOf(memberOf(value, "$ref"));
  return reference.startsWith("#/") ? valueAt(reading.document, reference.slice(1)) : value;
};

/** What many operations inherit is told once. */
export const reportOnce = (reading: ContractReading, text: string): void => {
  if (!reading.problems.includes(text)) {
    reading.problems.push(text);
  }
};

/** A list as Java's toString writes it, such as [a, b]. */
export const listText = (values: Iterable<string>): string => `[${[...values].join(", ")}]`;

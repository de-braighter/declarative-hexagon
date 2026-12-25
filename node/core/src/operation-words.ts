import { strippedOf } from "./java-text.ts";
import { type Json, textAt } from "./json.ts";

/** A text that ends a sentence already, so no point follows it. */
const ENDS_A_SENTENCE = /[.!?]$/;

/** The summary and the description of an operation of the contract as one text, or an empty one, as Java joins them. */
export const wordsOf = (operation: Json): string => {
  const summary = strippedOf(textAt(operation, "summary"));
  const description = strippedOf(textAt(operation, "description"));
  if (summary === "" || description === "") {
    return summary + description;
  }
  return `${summary}${ENDS_A_SENTENCE.test(summary) ? " " : ". "}${description}`;
};

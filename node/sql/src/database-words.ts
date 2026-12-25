import { DatabaseError } from "pg";

/** The members of an answer of PostgreSQL that pgjdbc writes after its message, in its order and its words. */
const PARTS = [
  ["detail", "Detail"],
  ["hint", "Hint"],
  ["position", "Position"],
  ["where", "Where"],
] as const;

/**
 * The words of a failure as the Java build gives them: an answer of PostgreSQL as pgjdbc writes it, with its
 * severity first and each part on a line of its own; any other failure by its message, in the words of the driver of
 * Node.js, which differ from those of pgjdbc.
 */
export const databaseWordsOf = (error: unknown): string => {
  if (!(error instanceof DatabaseError)) {
    return error instanceof Error ? error.message : String(error);
  }
  const parts = PARTS.filter(([member]) => error[member] !== undefined).map(
    ([member, word]) => `\n  ${word}: ${error[member]}`,
  );
  return `${error.severity ?? "ERROR"}: ${error.message}${parts.join("")}`;
};

/** A failure of the database while the tables of a start are prepared, in the Java build's words. */
export const preparationFailureOf = (error: unknown): Error =>
  new Error(`The tables could not be prepared: ${databaseWordsOf(error)}`, { cause: error });

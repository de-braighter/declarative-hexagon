import type { Resource } from "@de-braighter/hexagon-core";
import { invalidProblemOf } from "@de-braighter/hexagon-flow";
import { isAnswerOfDatabase } from "./connections.ts";
import { databaseWordsOf } from "./database-words.ts";

/** SQL states of class 22 mean that a value does not fit, for example a number with too many digits. */
const DATA_EXCEPTION = "22";

/** A failure of a statement as the Java build answers it: a value that does not fit is the caller's mistake. */
export const failureOf = (resource: Resource, error: unknown): Error =>
  isAnswerOfDatabase(error) && error.code.startsWith(DATA_EXCEPTION)
    ? invalidProblemOf("A value is out of range")
    : new Error(`${resource.path}: ${databaseWordsOf(error)}`, { cause: error });

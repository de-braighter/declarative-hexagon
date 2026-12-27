import {
  type Channel,
  isObject,
  type Json,
  type JsonObject,
  jsonOfText,
  memberOf,
  membersOf,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { invalidProblemOf, Problem, withoutMember } from "@de-braighter/hexagon-flow";

/** A check of a payload against the schema of its channel. */
export type PayloadCheck = (payload: JsonObject) => void;

/**
 * The check of JSON Schema that the application uses, the same as for its requests, so that a message is judged as
 * a body is. It throws a problem for a value that breaks the schema.
 */
export type SchemaCheckOf = (schema: JsonObject) => (value: Json) => void;

/**
 * Refuses a payload that breaks the schema of its channel, as a problem of the request that names the channel and
 * every mistake, sorted, as the Java build words it. The words of a mistake are those of the validator.
 */
export const payloadCheckOf = (
  address: string,
  channel: Channel,
  schemaCheckOf: SchemaCheckOf,
): PayloadCheck => {
  const check = schemaCheckOf(isObject(channel.payload) ? channel.payload : {});
  return (payload) => {
    try {
      check(payload);
    } catch (problem) {
      throw problem instanceof Problem ? invalidProblemOf(`${address}: ${problem.message}`) : problem;
    }
  };
};

/** A copy of a payload that keeps every digit of its numbers, as Jackson's deepCopy does. */
export const copyOf = (payload: JsonObject): JsonObject => {
  const copy: Json = jsonOfText(textOfJson(payload));
  return isObject(copy) ? copy : {};
};

/** The payload without the members that `isKept` refuses, every digit of the rest kept. */
export const onlyMembersOf = (payload: JsonObject, isKept: (name: string) => boolean): JsonObject =>
  membersOf(payload)
    .map(([name]) => name)
    .filter((name) => !isKept(name))
    .reduce(withoutMember, payload);

/** The properties that the schema of a channel names; none if it names none. */
export const namedPropertiesOf = (channel: Channel): ReadonlySet<string> =>
  new Set(membersOf(memberOf(channel.payload, "properties")).map(([name]) => name));

import { type Json, type JsonObject, memberOf, type Resource, textAt } from "@de-braighter/hexagon-core";
import { withExactMember } from "@de-braighter/hexagon-flow";

/** What stands in place of a value that the contract says nobody may read. */
const HIDDEN = "hidden";

/** The item without the values that the contract calls writeOnly, or a password. */
export const withoutSecrets = ({ properties }: Pick<Resource, "properties">, item: JsonObject): JsonObject =>
  [...properties]
    .filter(([name, schema]) => Object.hasOwn(item, name) && isSecret(schema))
    .reduce((hidden, [name]) => withExactMember(hidden, name, HIDDEN), item);

const isSecret = (schema: Json): boolean =>
  memberOf(schema, "writeOnly") === true || textAt(schema, "format") === "password";

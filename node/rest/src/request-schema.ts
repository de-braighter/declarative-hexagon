import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  objectOfMembers,
  withMember,
} from "@de-braighter/hexagon-core";
import { withoutBoundsOf } from "./exact-bounds.ts";

/**
 * The schema of an item or of an input as it applies to requests: a required read-only property is required in
 * responses only, as OpenAPI says, a managed rule value is no input, and an unknown field is refused unless the
 * schema says otherwise, since refusing it is better than losing it without a word. The bounds of a number are
 * judged on every digit, beside the schema, see exact-bounds.ts.
 */
export const requestSchemaOf = (
  declared: JsonObject,
  known: ReadonlyMap<string, Json>,
  managed: ReadonlySet<string>,
): JsonObject => {
  const required = requiredNamesOf(declared).filter((name) => memberOf(known.get(name), "readOnly") !== true);
  const properties = objectOfMembers(
    [...known].map(([name, property]) => [name, managed.has(name) ? {} : withoutBoundsOf(property)] as const),
  );
  const members = [
    ...membersOf(declared).filter(([name]) => !["type", "required", "properties"].includes(name)),
    ["type", "object"] as const,
    ["required", required] as const,
    ["properties", properties] as const,
  ];
  const schema = objectOfMembers(members, declared);
  return memberOf(declared, "additionalProperties") === undefined
    ? withMember(schema, "additionalProperties", false)
    : schema;
};

const requiredNamesOf = (schema: JsonObject): readonly string[] => {
  const required = memberOf(schema, "required");
  return Array.isArray(required) ? required.filter((name): name is string => typeof name === "string") : [];
};

/**
 * The schema of the search parameters, with the components of the contract for its references. The bounds of a number,
 * those of a long of Java included, are judged on every digit beside it, as for a body.
 */
export const parameterSchemaOf = (
  parameters: ReadonlyMap<string, JsonObject>,
  components: Json | undefined,
): JsonObject => {
  const properties = objectOfMembers(
    [...parameters].map(([name, parameter]) => {
      const schema = memberOf(parameter, "schema");
      return [name, isObject(schema) ? withoutBoundsOf(schema) : (schema ?? null)] as const;
    }),
  );
  return objectOfMembers(
    components === undefined
      ? [["properties", properties]]
      : [
          ["properties", properties],
          ["components", components],
        ],
  );
};

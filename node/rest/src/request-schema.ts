import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  objectOfMembers,
  SchemaType,
  typeOf,
  withMember,
} from "@de-braighter/hexagon-core";
import { withoutBoundsOf } from "./exact-bounds.ts";

/** The range of a long of Java. A JavaScript number holds the lower end exactly and the upper one as 2^63. */
const LEAST_LONG = -(2 ** 63);
const MOST_LONG = 2 ** 63 - 1;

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

/** The schema of the search parameters, with the components of the contract for its references. */
export const parameterSchemaOf = (
  parameters: ReadonlyMap<string, JsonObject>,
  components: Json | undefined,
): JsonObject => {
  const properties = objectOfMembers(
    [...parameters].map(([name, parameter]) => {
      const schema = memberOf(parameter, "schema");
      return [name, isObject(schema) ? within64BitsOf(schema) : (schema ?? null)] as const;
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

/** Larger integers would be valid JSON, but no layer below could handle them. */
const within64BitsOf = (property: Json): Json => {
  if (!isObject(property) || typeOf(property) !== SchemaType.integer) {
    return property;
  }
  const withLeast =
    memberOf(property, "minimum") === undefined ? withMember(property, "minimum", LEAST_LONG) : property;
  return memberOf(withLeast, "maximum") === undefined
    ? withMember(withLeast, "maximum", MOST_LONG)
    : withLeast;
};

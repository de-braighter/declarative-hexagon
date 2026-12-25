import {
  elementsOf,
  type Input,
  isObject,
  isTrueAt,
  type Json,
  type JsonObject,
  memberOf,
  Operations,
  objectOfMembers,
  type Resource,
  segmentOf,
  textAt,
  withMember,
} from "@de-braighter/hexagon-core";
import { withExactMember, withoutMember } from "@de-braighter/hexagon-flow";
import type { Offer } from "@de-braighter/hexagon-rest";
import { bundledOf } from "./schema-bundle.ts";

/** The arguments of a tool of its own, apart from the properties of an item, so a property may be called id. */
export const Argument = { id: "id", version: "version", values: "values" } as const;
export type Argument = (typeof Argument)[keyof typeof Argument];

type Member = readonly [string, Json];

/** What a tool takes, as a schema that stands alone, as Java's Tool writes it. */
export const inputSchemaOf = (offer: Offer): JsonObject => {
  const { resource, operation } = offer;
  const properties: Member[] = [];
  const required: string[] = [];
  if (operation.isOnItem) {
    properties.push([
      Argument.id,
      objectOfMembers([
        ["type", "string"],
        ["minLength", 1],
      ]),
    ]);
    required.push(Argument.id);
  }
  if (takesVersion(offer)) {
    const version = objectOfMembers([
      ["type", "string"],
      ["description", "As reading the item has answered it"],
    ]);
    properties.push([Argument.version, version]);
    required.push(Argument.version);
  }
  const taken = takenOf(offer);
  properties.push(...taken.properties);
  required.push(...taken.required);
  const schema = objectOfMembers([
    ["type", "object"],
    ["properties", objectOfMembers(properties)],
    ...(required.length === 0 ? [] : [["required", required] as const]),
    ["additionalProperties", false],
  ]);
  return bundledOf(schema, memberOf(resource.schema, "components"));
};

/** Whether a change of the item needs the version that reading it answered. */
export const takesVersion = (offer: Offer): boolean =>
  offer.operation.isOnItem &&
  offer.operation.name !== Operations.read.name &&
  offer.resource.versioning.expected;

/** What the contract lets a caller give to an action, where it lets it give anything. */
const inputOf = (offer: Offer): Input | undefined =>
  offer.operation.isAction ? offer.resource.actions.get(segmentOf(offer.operation))?.input : undefined;

interface Taken {
  readonly properties: readonly Member[];
  readonly required: readonly string[];
}

/** The parameters of a list, or the values of an item or of an input, with what of them is required. */
const takenOf = (offer: Offer): Taken => {
  const { resource, operation } = offer;
  if (operation.name === Operations.list.name) {
    return parametersOf(resource);
  }
  if (operation.name === Operations.create.name || operation.name === Operations.update.name) {
    const values = valuesOf(resource, resource.schema, resource.properties, true);
    return { properties: [[Argument.values, values]], required: [Argument.values] };
  }
  const input = inputOf(offer);
  if (input === undefined) {
    return { properties: [], required: [] };
  }
  const values = valuesOf(resource, input.schema, input.properties, false);
  return { properties: [[Argument.values, values]], required: input.isRequired ? [Argument.values] : [] };
};

const parametersOf = (resource: Resource): Taken => {
  const properties = [...resource.parameters].map(
    ([name, parameter]) => [name, parameterSchemaOf(parameter)] as const,
  );
  const isAsked = ([name, schema]: readonly [string, JsonObject]): boolean =>
    isTrueAt(resource.parameters.get(name), "required") && memberOf(schema, "default") === undefined;
  return { properties, required: properties.filter(isAsked).map(([name]) => name) };
};

const parameterSchemaOf = (parameter: JsonObject): JsonObject => {
  const declared = memberOf(parameter, "schema");
  const schema = isObject(declared) ? declared : {};
  const description = memberOf(parameter, "description");
  return description !== undefined && memberOf(schema, "description") === undefined
    ? withExactMember(schema, "description", description, { holder: parameter, key: "description" })
    : schema;
};

/** The schema of an item or of an input, without what is not the caller's to give. */
const valuesOf = (
  resource: Resource,
  declared: JsonObject,
  known: ReadonlyMap<string, Json>,
  isItem: boolean,
): JsonObject => {
  const managed = new Set([...resource.ruleBindings.values()].flatMap((binding) => [...binding.outputs]));
  const isOwn = (name: string, property: Json): boolean =>
    isTrueAt(property, "readOnly") || (isItem && managed.has(name));
  const properties = [...known].filter(([name, property]) => !isOwn(name, property));
  const names = new Set(properties.map(([name]) => name));
  const declaredRequired = memberOf(declared, "required");
  const isKnownAt = (_element: Json, position: number): boolean =>
    names.has(textAt(declaredRequired, position));
  const required = elementsOf(declaredRequired).filter(isKnownAt);
  const typed = withMember(withoutMember(declared, "components"), "type", "object");
  const withProperties = withMember(typed, "properties", objectOfMembers(properties));
  const withRequired =
    required.length === 0
      ? withoutMember(withProperties, "required")
      : withMember(withProperties, "required", required);
  return memberOf(withRequired, "additionalProperties") === undefined
    ? withMember(withRequired, "additionalProperties", false)
    : withRequired;
};

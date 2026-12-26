import {
  isObject,
  type Json,
  Operations,
  objectOfMembers,
  SchemaType,
  typeOf,
} from "@de-braighter/hexagon-core";
import { type Drawing, resourceAt, type ViewObject } from "./drawing.ts";
import { hasMember, memberAt, placeAt, textOfPlace, textOr } from "./node-text.ts";
import { withoutIdOf, wordsOf } from "./words.ts";

/** What a page can use of the schema of a value, in this order. */
const SCHEMA_WORDS = [
  "type",
  "enum",
  "format",
  "description",
  "pattern",
  "minimum",
  "maximum",
  "exclusiveMinimum",
  "exclusiveMaximum",
  "minLength",
  "maxLength",
  "minItems",
  "default",
];

const ID = "id";

/** The differences of a field, or that it cannot have any, as a search that no property is named like. */
export interface Own {
  readonly value: Json | undefined;
  readonly mayDiffer: boolean;
}

/** A field of a page: its name, what the page can use of its schema, the item it refers to, and its words. */
export const fieldOf = (
  drawing: Drawing,
  where: string,
  name: string,
  property: Json,
  own: Own,
): ViewObject => {
  const field: ViewObject = { name, schema: schemaOf(property) };
  const refers = own.mayDiffer && hasMember(own.value, "from");
  if (refers) {
    referTo(drawing, `${where}: fields: ${name}`, property, own.value, field);
  }
  const fallback = wordsOf(refers ? withoutIdOf(name) : name);
  field.label = own.mayDiffer ? textOr(own.value, "label", fallback) : fallback;
  return field;
};

/** The words of the schema that a page can use, with the type as Java's Resource.type gives it. */
const schemaOf = (property: Json): Json => {
  const members: [string, Json][] = SCHEMA_WORDS.filter((word) => hasMember(property, word)).map((word) => [
    word,
    memberAt(property, word) ?? null,
  ]);
  const type = typeOf(property);
  const typeAt = members.findIndex(([word]) => word === "type");
  if (typeAt >= 0) {
    members[typeAt] = ["type", type];
  } else {
    members.push(["type", type]);
  }
  return objectOfMembers(members, isObject(property) ? property : undefined);
};

/** The property holds the id of an item of another resource, which a person chooses by the property `show`. */
const referTo = (
  drawing: Drawing,
  where: string,
  property: Json,
  own: Json | undefined,
  field: ViewObject,
): void => {
  const path = textOfPlace(placeAt(own, "from"));
  const other = resourceAt(drawing, path);
  if (other === undefined) {
    drawing.problems.push(`${where}: from: the contract has no resource ${path}`);
    return;
  }
  if (!other.operations.has(Operations.list)) {
    drawing.problems.push(`${where}: from: ${path} has no list to choose from`);
  }
  if (typeOf(property) !== SchemaType.string) {
    drawing.problems.push(`${where}: from: an id is a text, this property is not`);
  }
  const show = textOr(own, "show", firstTextOf(other.properties));
  if (!other.properties.has(show)) {
    drawing.problems.push(`${where}: show: ${path} has no property '${show}'`);
  }
  field.from = drawing.place + path;
  field.show = show;
};

/** The first property other than the id that holds a text, or else the id. */
const firstTextOf = (properties: ReadonlyMap<string, Json>): string =>
  [...properties].find(([name, property]) => name !== ID && typeOf(property) === SchemaType.string)?.[0] ??
  ID;

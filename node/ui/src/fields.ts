import { isObject, isTrueAt, type Json, SchemaType, sizeOf, typeOf } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { fieldOf } from "./field.ts";
import { addTones, addWhen } from "./layout.ts";
import { reportUnknown } from "./named.ts";
import { hasMember, memberAt, namesOf, placeAt, textOfPlace, textOr, visitedTextsOf } from "./node-text.ts";
import { resolvedOf } from "./resolved.ts";
import { addDecimals, addValues } from "./shown-values.ts";
import { wordsOf } from "./words.ts";

/** The types of a value that a page has a single field for. */
const PLAIN = new Set<string>([SchemaType.string, SchemaType.integer, SchemaType.number, SchemaType.boolean]);

/** Where fields come from: the properties of a schema, the schema that says which are required, and the differences. */
export interface FieldSource {
  readonly where: string;
  readonly properties: ReadonlyMap<string, Json>;
  readonly schema: Json;
  readonly own: Json | undefined;
  /** A property that gets no field, such as the id. */
  readonly without?: string;
  /** The properties of the item whose fields these are; none for an entry or an input. */
  readonly item?: ReadonlyMap<string, Json>;
}

/** The fields of the properties, each with whether it is required and read-only, and its entries if it has any. */
export const fieldsOf = (drawing: Drawing, source: FieldSource): Json[] => {
  reportUnknown(
    drawing,
    `${source.where}: fields`,
    source.own,
    new Set(source.properties.keys()),
    "property",
  );
  const required = new Set(visitedTextsOf(memberAt(source.schema, "required")));
  const fields: Json[] = [];
  for (const [name, property] of source.properties) {
    if (name !== source.without) {
      fields.push(propertyFieldOf(drawing, source, name, property, required));
    }
  }
  return fields;
};

const propertyFieldOf = (
  drawing: Drawing,
  source: FieldSource,
  name: string,
  property: Json,
  required: ReadonlySet<string>,
): ViewObject => {
  const own = memberAt(source.own, name);
  const field = fieldOf(drawing, source.where, name, property, { value: own, mayDiffer: true });
  field.required = required.has(name);
  field.readOnly = isTrueAt(property, "readOnly");
  const where = `${source.where}: fields: ${name}`;
  addEntries(drawing, { where, property, root: source.schema, own }, field);
  addTones(drawing, where, property, own, field);
  addValues(drawing, where, property, own, field);
  addDecimals(drawing, where, property, own, field);
  addWhen(drawing, { where, name, own, item: source.item }, field);
  return field;
};

interface EntrySource {
  readonly where: string;
  readonly property: Json;
  readonly root: Json;
  readonly own: Json | undefined;
}

/** A page can enter a list whose entries are objects of single values. What else a list may hold it only shows. */
const addEntries = (drawing: Drawing, source: EntrySource, field: ViewObject): void => {
  const entry = resolvedOf(memberAt(source.property, "items"), source.root);
  const inside = insideOf(entry, source.root);
  const isEntered =
    typeOf(source.property) === SchemaType.array && inside.size > 0 && [...inside.values()].every(isPlain);
  if (!isEntered) {
    if (hasMember(source.own, "fields") || hasMember(source.own, "entry")) {
      drawing.problems.push(
        `${source.where}: only a list of objects with single values has fields and an entry`,
      );
    }
    return;
  }
  field.entry = textOr(source.own, "entry", entryNameOf(source.property));
  const others = memberAt(entry, "additionalProperties");
  if (others === false && sizeOf(memberAt(entry, "patternProperties")) === 0) {
    field.closed = true;
  }
  const own = memberAt(source.own, "fields");
  field.fields = fieldsOf(drawing, { where: source.where, properties: inside, schema: entry ?? null, own });
};

const isPlain = (property: Json): boolean => PLAIN.has(typeOf(property));

/** The properties of an entry that are objects once their references are followed. */
const insideOf = (entry: Json | undefined, root: Json): ReadonlyMap<string, Json> => {
  const inside = new Map<string, Json>();
  const properties = memberAt(entry, "properties");
  for (const name of namesOf(properties)) {
    const known = resolvedOf(memberAt(properties, name), root);
    if (isObject(known)) {
      inside.set(name, known);
    }
  }
  return inside;
};

/** The words for one entry: the name of its schema, or Entry. */
const entryNameOf = (property: Json): string => {
  const reference = textOfPlace(placeAt(memberAt(property, "items"), "$ref"));
  return reference === "" ? "Entry" : wordsOf(reference.slice(reference.lastIndexOf("/") + 1));
};

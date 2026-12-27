import {
  isTrueAt,
  type Json,
  memberOf,
  membersOf,
  type Resource,
  SchemaType,
  sizeOf,
} from "@de-braighter/hexagon-core";
import { hasType, type ItemSchema } from "./item-schema.ts";

/** A name that a path of a definition can read. */
const NAME = /^[A-Za-z_][A-Za-z0-9_]*$/;

/** A definition as the file of documents writes one, key by key. */
export type Definition = Readonly<Record<string, unknown>>;

/**
 * The document of a resource that declares nothing: the item's name as the title, its values as fields, and a table
 * for each of its lists. A property that is only written, or whose name no path can read, is left out.
 */
export const standardDefinitionOf = (resource: Resource, { resolvedOf }: ItemSchema): Definition => {
  const shown = [...resource.properties]
    .map(([name, property]) => [name, resolvedOf(property)] as const)
    .filter(([name, property]) => isShown(name, property));
  const fields = shown.filter(([, property]) => !isListed(property)).flatMap(fieldsOf(resolvedOf));
  const tables = shown
    .filter(([, property]) => isListed(property))
    .flatMap(([name]) => [`## ${labelOf(name)}`, { table: name }]);
  const body = [...(fields.length === 0 ? [] : [{ fields }]), ...tables];
  return { title: resource.name, body: body.length === 0 ? [""] : body };
};

const isListed = (property: Json | undefined): boolean => hasType(property, SchemaType.array);

const isObjectOfMembers = (property: Json | undefined): boolean =>
  sizeOf(memberOf(property, "properties")) > 0;

/** The field of a value, or one for each plain member of an object. */
const fieldsOf =
  (resolvedOf: ItemSchema["resolvedOf"]) =>
  ([name, property]: readonly [string, Json | undefined]): readonly Record<string, string>[] => {
    if (!isObjectOfMembers(property)) {
      return [{ [labelOf(name)]: name }];
    }
    return membersOf(memberOf(property, "properties"))
      .map(([member, inner]) => [member, resolvedOf(inner)] as const)
      .filter(([member, inner]) => isShown(member, inner) && !isObjectOfMembers(inner) && !isListed(inner))
      .map(([member]) => ({ [`${labelOf(name)} ${member}`]: `${name}.${member}` }));
  };

const isShown = (name: string, property: Json | undefined): boolean =>
  NAME.test(name) && !isTrueAt(property, "writeOnly");

const labelOf = (name: string): string => name.slice(0, 1).toUpperCase() + name.slice(1);

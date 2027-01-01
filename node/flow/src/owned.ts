import { isTrueAt, type JsonObject, type Resource, textAt } from "@de-braighter/hexagon-core";
import { withExactMember } from "./exact-member.ts";
import type { Owner } from "./page.ts";
import type { Person } from "./person.ts";
import { Problem } from "./problem.ts";
import { HttpStatus } from "./status.ts";

/**
 * Whose items alone the person may see and change, or undefined for those of everybody: of a resource without own
 * items, for a person with a role that sees all, and where nobody acts, such as for a message.
 */
export const ownerOf = ({ own }: Resource, person: Person | undefined): Owner | undefined =>
  own === undefined || person === undefined || own.all.some((role) => person.has(role))
    ? undefined
    : { property: own.by, id: person.id };

/** An item of somebody else is not there for the person. */
export const isSeenBy = (resource: Resource, item: JsonObject, person: Person | undefined): boolean => {
  const owner = ownerOf(resource, person);
  return owner === undefined || isOwnedBy(item, owner);
};

export const isOwnedBy = (item: JsonObject, { property, id }: Owner): boolean =>
  Object.hasOwn(item, property) && item[property] === id;

/** The new item, which belongs to whoever makes it, unless somebody who may says otherwise. */
export const ownedByMakerOf = (
  resource: Resource,
  item: JsonObject,
  person: Person | undefined,
): JsonObject => {
  const { own } = resource;
  if (own === undefined || person === undefined) {
    return item;
  }
  if (!isTrueAt(resource.properties.get(own.by), "readOnly")) {
    return keptByOwnerOf(resource, item, person);
  }
  const owned = withExactMember(item, own.by, person.id);
  return own.name === undefined ? owned : withExactMember(owned, own.name, person.name);
};

/** The item as the person may write it: whoever sees only the own items cannot give one away. */
export const keptByOwnerOf = (
  resource: Resource,
  item: JsonObject,
  person: Person | undefined,
): JsonObject => {
  const owner = ownerOf(resource, person);
  if (owner === undefined || isTrueAt(resource.properties.get(owner.property), "readOnly")) {
    return item;
  }
  const { property, id } = owner;
  if ((item[property] ?? null) === null) {
    return withExactMember(item, property, id);
  }
  if (textAt(item, property) !== id) {
    const message = "names somebody else, but you may only write your own items";
    throw new Problem(HttpStatus.unprocessableContent, `'${property}' ${message}`, [{ property, message }]);
  }
  return item;
};

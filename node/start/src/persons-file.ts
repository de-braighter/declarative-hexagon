import {
  isList,
  isObject,
  type Json,
  membersOf,
  PERSONS,
  Unreadable,
  yamlOf,
} from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";

/** The roles of each invented person by name, in the order of the file. */
export type RolesByName = ReadonlyMap<string, ReadonlySet<string>>;

const isListOfRoles = (value: Json): value is readonly string[] =>
  isList(value) && value.every((role) => typeof role === "string");

/**
 * The persons of a YAML file with a line for each, such as Lea: [LEAD], read as Java's InventedPersons reads it.
 * Anything else stops the start, in the same words as there.
 */
export const rolesByNameOf = (file: string): RolesByName => {
  const persons = personsOf(file);
  const lines = isObject(persons) ? membersOf(persons) : [];
  if (!isObject(persons) || !lines.every(([, roles]) => isListOfRoles(roles))) {
    throw new Error(`${file}: every line must name a person and a list of roles, such as Lea: [LEAD]`);
  }
  // Each line holds a list of texts, as the check above has found.
  return new Map(lines.map(([name, roles]) => [name, new Set(roles as readonly string[])]));
};

/** The YAML of the file. The two builds read YAML with different libraries, so neither names the library's words. */
const personsOf = (file: string): Json => {
  try {
    return yamlOf(diskFileOf(file), PERSONS);
  } catch (error) {
    if (error instanceof Unreadable) {
      throw new Error(`${file}: the persons cannot be read as YAML`);
    }
    throw error;
  }
};

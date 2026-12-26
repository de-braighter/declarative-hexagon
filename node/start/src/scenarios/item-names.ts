import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  listOfElements,
  memberOf,
  membersOf,
  objectOfMembers,
  sizeOf,
  textAt,
} from "@de-braighter/hexagon-core";

/** The member that names an item of a step before, in the place of its id. */
const ITEM = "item";

/** Whether an entry of a list holds a name here, such as { item: train }, and not an object of its own. */
const isName = (value: Json): boolean =>
  isObject(value) && sizeOf(value) === 1 && typeof memberOf(value, ITEM) === "string";

/** The names of items in what a step says, which may also stand inside the entries of a list. */
export const itemNamesOf = (said: Json): readonly string[] => {
  if (isList(said)) {
    return said.flatMap((entry) =>
      insidesOf(entry)
        .filter(isName)
        .map((inside) => textAt(inside, ITEM)),
    );
  }
  return isObject(said) ? [textAt(said, ITEM)] : [];
};

/** What stands inside an entry of a list, which may be an object or a list itself. */
const insidesOf = (entry: Json): readonly Json[] =>
  isList(entry) ? entry : membersOf(entry).map(([, inside]) => inside);

/** What a step says, with the id for each name of an item. An entry of a list is never a name, but may hold some. */
export const withIdsOf = (said: Json, idsByName: ReadonlyMap<string, string>): Json => {
  if (isList(said)) {
    return listOfElements(
      said.map((entry) => (isObject(entry) ? entryWithIdsOf(entry, idsByName) : entry)),
      said,
    );
  }
  return isObject(said) ? idOf(said, idsByName) : said;
};

const entryWithIdsOf = (entry: JsonObject, idsByName: ReadonlyMap<string, string>): JsonObject =>
  objectOfMembers(
    membersOf(entry).map(([name, inside]) => [name, isName(inside) ? idOf(inside, idsByName) : inside]),
    entry,
  );

const idOf = (name: Json, idsByName: ReadonlyMap<string, string>): Json =>
  idsByName.get(textAt(name, ITEM)) ?? null;

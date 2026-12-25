import {
  isList,
  isObject,
  REVISION_COLUMN,
  type Resource,
  SchemaType,
  typeOf,
} from "@de-braighter/hexagon-core";
import { type ChangeState, rowsTextOf } from "./change-state.ts";
import { type Place, placeTextOf } from "./migration-place.ts";
import { isNumberType } from "./migration-values.ts";
import type { MadeColumn } from "./record.ts";
import { type SqlValue, sqlValueAt } from "./values.ts";

/** Brings one column to the type that the contract asks for, as the Java build's Change.followColumn does. */
export const followColumn = async (
  change: ChangeState,
  place: Place,
  type: string,
  columns: Map<string, MadeColumn>,
): Promise<void> => {
  const isRevision = place.column === REVISION_COLUMN;
  const earlier = columns.get(place.column ?? "");
  const before =
    isRevision || earlier?.isServed !== false ? earlier : await unservedOf(change, place, type, columns);
  if (before === RETURNS || !(await isTyped(change, place, type, columns, before))) {
    return;
  }
  const isNew = before === undefined || !before.isServed;
  // While nobody kept the revisions up, items may have changed under the old ones.
  if (isRevision && isNew) {
    change.changed.add(place.table);
  }
  if (!isRevision && isNew) {
    await giveDefault(change, place);
  }
};

/** What a column that the contract did not know last time stands for, or RETURNS where that is a question. */
const RETURNS = "returns";

const unservedOf = async (
  change: ChangeState,
  place: Place,
  type: string,
  columns: Map<string, MadeColumn>,
): Promise<MadeColumn | undefined | typeof RETURNS> => {
  const name = place.column ?? "";
  const before = columns.get(name);
  const rows = await change.statements.rowsOf(place.table, name);
  if (returns(change, place, rows)) {
    return RETURNS;
  }
  if (rows > 0) {
    change.changed.add(place.table); // nobody has seen it in the item meanwhile
  }
  // An empty column's type is free. One that holds what a keep kept keeps its type, see the refusal of isTyped.
  if (rows > 0 || before?.type === type) {
    return before;
  }
  await change.statements.drop(place.table, name);
  columns.delete(name);
  return undefined;
};

/** Makes the column, or widens it, and answers false where its type cannot become the contract's. */
const isTyped = async (
  change: ChangeState,
  place: Place,
  type: string,
  columns: Map<string, MadeColumn>,
  before: MadeColumn | undefined,
): Promise<boolean> => {
  const name = place.column ?? "";
  if (before === undefined) {
    await change.statements.makeColumn(place.table, name, type);
  } else if (before.type === SchemaType.integer && type === SchemaType.number) {
    await change.statements.widen(place.table, name);
  } else if (before.type !== type) {
    change.problems.push(
      `The column ${placeTextOf(place)} has the type ${before.type}, and the contract asks for ${type}. A property with a new name can have the new type`,
    );
    return false;
  } else {
    return true;
  }
  columns.set(name, { type, isServed: true });
  return true;
};

/** What is required and has a default is never missing in a new item, so it is not in an old one either. */
export const giveDefault = async (change: ChangeState, place: Place): Promise<void> => {
  for (const resource of change.resources) {
    for (const [value, isNumber] of resource.table === place.table
      ? defaultsOf(resource, place.column ?? "")
      : []) {
      if ((await change.statements.fill(place.table, place.column ?? "", value, isNumber)) > 0) {
        change.changed.add(place.table);
      }
    }
  }
};

/** The defaults of the required properties of the resource that the column holds, as a statement binds them. */
const defaultsOf = (resource: Resource, column: string): readonly (readonly [SqlValue, boolean])[] => {
  const required = resource.schema.required;
  return (isList(required) ? required : []).flatMap((property) => {
    const schema = typeof property === "string" ? resource.properties.get(property) : undefined;
    const value = isObject(schema) ? schema.default : undefined;
    const isHeld = typeof property === "string" && resource.columns.get(property) === column;
    // The default keeps the digits that the contract wrote where it stands.
    return isObject(schema) && isHeld && value !== undefined && value !== null
      ? [[sqlValueAt(schema, "default"), isNumberType(typeOf(schema))] as const]
      : [];
  });
};

/** Data from an earlier life of a name may be of another kind, or not meant for the people of today. */
export const returns = (change: ChangeState, place: Place, rows: number): boolean => {
  const text = placeTextOf(place);
  if (rows === 0 || change.kept.has(text) || change.kept.has(place.table)) {
    return false;
  }
  change.problems.push(
    `The contract knows ${text} again, and the database still holds ${rowsTextOf(rows)} from before. Write into the migrations whether to drop or to keep them: { drop: [${text}] } or { keep: [${text}] }`,
  );
  return true;
};

import { SchemaType } from "@de-braighter/hexagon-core";
import { type ChangeState, isServing } from "./change-state.ts";
import { placeTextOf } from "./migration-place.ts";
import { type Fill, isNumberType, isTypeFitting } from "./migration-values.ts";

export const fillPlace = async (change: ChangeState, fill: Fill): Promise<void> => {
  const { statements } = change;
  const { place, type } = fill;
  const columns = change.made.columnsByTable.get(place.table);
  const name = place.column ?? "";
  if (columns === undefined) {
    return;
  }
  let column = columns.get(name);
  if (
    column !== undefined &&
    !column.isServed &&
    name !== (await statements.keyOf(place.table)) &&
    (await statements.rowsOf(place.table, name)) === 0
  ) {
    // It is empty and from before, so nothing of it counts, also not its type.
    await statements.drop(place.table, name);
    column = undefined;
  }
  if (column === undefined) {
    // In a table that was given up, the question is still about the whole table.
    const isServed = isServing(change.made, place.table);
    await statements.makeColumn(place.table, name, type);
    columns.set(name, { type, isServed });
  } else if (column.type === SchemaType.integer && type === SchemaType.number) {
    // A version that this database has never seen may have made it wider. Otherwise the contract says so later.
    await statements.widen(place.table, name);
    columns.set(name, { type, isServed: column.isServed });
  } else if (!isTypeFitting(type, column.type)) {
    change.problems.push(
      `migrations: ${placeTextOf(place)} has the type ${column.type}, and '${fill.shown}' has the type ${type}`,
    );
    return;
  }
  if ((await statements.fill(place.table, name, fill.bound, isNumberType(type))) > 0) {
    change.changed.add(place.table);
  }
};

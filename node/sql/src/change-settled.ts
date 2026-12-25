import type { Resource } from "@de-braighter/hexagon-core";
import { isSameRan, ranOf } from "./change-entries.ts";
import { checkOf, tableColumnsOf, wantedOf } from "./fingerprint.ts";
import type { Entry } from "./migrations-file.ts";
import type { Made, MadeColumn } from "./record.ts";
import { shapesOf } from "./shapes.ts";

/** Whether the database is already what the contract and the migrations ask for, as the Java build's Change.settled judges it. */
export const isSettled = (made: Made, entries: readonly Entry[], resources: readonly Resource[]): boolean =>
  made.columnsByTable.size > 0 &&
  made.entries.length === entries.length &&
  entries.every((entry, position) => isSameRan(made.entries[position], ranOf(entry))) &&
  isHoldingWordsOf(made, entries) &&
  isSameMap(made.shapesByPlace, shapesOf(resources)) &&
  isServingColumnsOf(made, resources) &&
  isCheckedOf(made, resources);

const isServingColumnsOf = (made: Made, resources: readonly Resource[]): boolean => {
  const isServingTable = ([table, columns]: readonly [string, ReadonlyMap<string, MadeColumn>]): boolean =>
    isSameMap(servedOf(columns), tableColumnsOf(resources, table));
  return [...made.columnsByTable].every(isServingTable);
};

const isCheckedOf = (made: Made, resources: readonly Resource[]): boolean => {
  const isChecked = (table: string): boolean => checkOf(resources, table) === made.checkedByTable.get(table);
  return [...wantedOf(resources).keys()].every(isChecked);
};

/** Whether the record holds the words of each entry, as the file has them, and no older version has visited. */
const isHoldingWordsOf = (made: Made, entries: readonly Entry[]): boolean =>
  made.wordsByPosition.size === entries.length && entries.every(isHoldingWordsAt(made));

const isHoldingWordsAt =
  (made: Made) =>
  (entry: Entry, position: number): boolean => {
    const words = made.wordsByPosition.get(position);
    return words?.fingerprint === entry.fingerprint && words.words === entry.words && !words.isVisited;
  };

const isSameMap = (one: ReadonlyMap<string, string>, other: ReadonlyMap<string, string>): boolean =>
  one.size === other.size && [...one].every(([key, value]) => other.get(key) === value);

const servedOf = (columns: ReadonlyMap<string, MadeColumn>): ReadonlyMap<string, string> =>
  new Map([...columns].filter(([, column]) => column.isServed).map(([name, column]) => [name, column.type]));

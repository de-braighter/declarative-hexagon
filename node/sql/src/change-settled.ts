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
  [...made.columnsByTable].every(([table, columns]) =>
    isSameMap(servedOf(columns), tableColumnsOf(resources, table)),
  ) &&
  [...wantedOf(resources).keys()].every(
    (table) => checkOf(resources, table) === made.checkedByTable.get(table),
  );

/** Whether the record holds the words of each entry, as the file has them, and no older version has visited. */
const isHoldingWordsOf = (made: Made, entries: readonly Entry[]): boolean =>
  made.wordsByPosition.size === entries.length &&
  entries.every((entry, position) => {
    const words = made.wordsByPosition.get(position);
    return words?.fingerprint === entry.fingerprint && words.words === entry.words && !words.isVisited;
  });

const isSameMap = (one: ReadonlyMap<string, string>, other: ReadonlyMap<string, string>): boolean =>
  one.size === other.size && [...one].every(([key, value]) => other.get(key) === value);

const servedOf = (columns: ReadonlyMap<string, MadeColumn>): ReadonlyMap<string, string> =>
  new Map([...columns].filter(([, column]) => column.isServed).map(([name, column]) => [name, column.type]));

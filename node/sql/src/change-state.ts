import type { Resource } from "@de-braighter/hexagon-core";
import { wantedOf } from "./fingerprint.ts";
import type { Made, MadeColumn, MadeWords } from "./record.ts";
import type { Statements } from "./statements.ts";

/** The record of the tables while a start changes them, as the Java build's Made holds it: every part may change. */
export interface WorkingMade {
  readonly columnsByTable: Map<string, Map<string, MadeColumn>>;
  readonly checkedByTable: Map<string, string | null>;
  readonly entries: (readonly [string, string])[];
  readonly wordsByPosition: Map<number, MadeWords>;
  readonly shapesByPlace: Map<string, string>;
}

/**
 * What one change of the tables works with, as the Java build's Change holds it.
 * @param kept what an entry of this start keeps: no rename, and what comes back is meant to, by the text of its place
 * @param changed the tables whose items look different from before
 */
export interface ChangeState {
  readonly statements: Statements;
  readonly made: WorkingMade;
  readonly resources: readonly Resource[];
  readonly wanted: ReadonlyMap<string, ReadonlyMap<string, string>>;
  readonly problems: string[];
  readonly says: (line: string) => void;
  readonly kept: Set<string>;
  readonly changed: Set<string>;
}

export const changeStateOf = (
  statements: Statements,
  made: Made,
  resources: readonly Resource[],
  problems: string[],
  says: (line: string) => void,
): ChangeState => ({
  statements,
  made: workingMadeOf(made),
  resources,
  wanted: wantedOf(resources),
  problems,
  says,
  kept: new Set(),
  changed: new Set(),
});

const workingMadeOf = (made: Made): WorkingMade => ({
  columnsByTable: new Map([...made.columnsByTable].map(([table, columns]) => [table, new Map(columns)])),
  checkedByTable: new Map(made.checkedByTable),
  entries: [...made.entries],
  wordsByPosition: new Map(made.wordsByPosition),
  shapesByPlace: new Map(made.shapesByPlace),
});

/** Whether the contract knew any column of the table when the application last started. */
export const isServing = (made: WorkingMade, table: string): boolean =>
  [...(made.columnsByTable.get(table)?.values() ?? [])].some((column) => column.isServed);

/** The keys of a map in the order of a TreeMap of Java, which compares texts by their UTF-16 code units. */
export const sortedKeysOf = <Value>(map: ReadonlyMap<string, Value>): readonly string[] =>
  [...map.keys()].sort((one, other) => (one < other ? -1 : Number(one > other)));

/** The column that holds the ids of the first resource of the table. */
export const idColumnOf = (resources: readonly Resource[], table: string): string =>
  resources.find((resource) => resource.table === table)?.columns.get("id") ?? "id";

export const rowsTextOf = (rows: number): string => (rows === 1 ? "1 row" : `${rows} rows`);

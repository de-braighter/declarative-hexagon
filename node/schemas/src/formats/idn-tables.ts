import { readFileSync } from "node:fs";

/** The tables of Unicode 3.2 that Java's IDN reads, learnt from it by conformance/http/idn/WriteIdnTables.java. */
export const IdnTable = {
  refused: "refused",
  rightToLeft: "right-to-left",
  leftToRight: "left-to-right",
} as const;
export type IdnTable = (typeof IdnTable)[keyof typeof IdnTable];

/** The first and the last code point of a range, both in it. */
type Range = readonly [number, number];

const TABLES_FILE = new URL("./idn-tables.txt", import.meta.url);
const HEX = 16;

const rangeOf = (text: string): Range => {
  const [first = "", last = first] = text.split("-");
  return [Number.parseInt(first, HEX), Number.parseInt(last, HEX)];
};

const tableEntryOf = (line: string): [string, readonly Range[]] => {
  const [name = "", ...ranges] = line.split(" ");
  return [name, ranges.map(rangeOf)];
};

/** The ranges of each table, read once, each in rising order. */
const rangesByTable: ReadonlyMap<string, readonly Range[]> = new Map(
  readFileSync(TABLES_FILE, "utf8").trim().split("\n").map(tableEntryOf),
);

/** Whether a code point stands in a table, found by halving its ranges. */
export const isInTable = (table: IdnTable, point: number): boolean => {
  const ranges = rangesByTable.get(table) ?? [];
  let low = 0;
  let high = ranges.length - 1;
  while (low <= high) {
    const middle = (low + high) >> 1;
    const [first, last] = ranges[middle] ?? [0, -1];
    if (point < first) {
      high = middle - 1;
    } else if (point > last) {
      low = middle + 1;
    } else {
      return true;
    }
  }
  return false;
};

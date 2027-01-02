import { AsyncLocalStorage } from "node:async_hooks";
import {
  fileLinksOf,
  highestNumberOf,
  historiesOf,
  type JsonObject,
  memberOf,
  type Resource,
  relatedPathsOf,
  storedResourceOf,
  textAt,
} from "@de-braighter/hexagon-core";
import { type Contents, fileStoreOf } from "./file-store.ts";
import { groupedStoreOf } from "./grouped-store.ts";
import { answerIn } from "./memory-answers.ts";
import { memoryStoreOf } from "./memory-store.ts";
import { type Row, type Table, tableOf } from "./memory-table.ts";
import type { NumberRow, Numbers } from "./numbering.ts";
import { type Neighbours, relatedStoreOf } from "./related-store.ts";
import type { Store } from "./store.ts";
import { totalledStoreOf } from "./totalled-store.ts";

/** The stores of the resources of one file in memory, which know each other's items where the file relates them. */
export const memoryStoresOf = (resources: ReadonlyMap<string, Resource>): ((resource: Resource) => Store) => {
  const relatedPaths = relatedPathsOf(resources);
  const tablesByPath = new Map<string, Table>();
  const storesByPath = new Map<string, Store>();
  const neighbours = neighboursIn(resources, tablesByPath, storesByPath);
  return (resource) => {
    const { groups } = resource;
    if (groups !== undefined) {
      return groupedStoreOf(resource, groups, () => itemsIn(tablesByPath, groups.of));
    }
    const stored = storedResourceOf(resource);
    const table = tableOf(stored);
    tablesByPath.set(resource.path, table);
    const store = fileStoreOf(resource, memoryStoreOf(stored, table), contentsIn(table));
    const isRelated = relatedPaths.has(resource.path);
    const related = relatedStoreOf(resource, store, resources, neighbours, isRelated);
    storesByPath.set(resource.path, related);
    return totalledStoreOf(resource, related, neighbours.ask);
  };
};

/** The contents of files, each in the row of its item, so that it comes and goes with it. */
const contentsIn = ({ rowsById }: Table): Contents => ({
  keep: async (id, content) => {
    const row = rowsById.get(id);
    if (row !== undefined) {
      rowsById.set(id, { ...row, content });
    }
  },
  of: async (id) => rowsById.get(id)?.content,
  forget: async () => undefined,
});

const itemsIn = (tablesByPath: ReadonlyMap<string, Table>, path: string): readonly JsonObject[] =>
  [...(tablesByPath.get(path)?.rowsById.values() ?? [])].map(({ item }) => item);

/** The last numbers, by the path of the resource, the property and the year. */
const numbersIn = (tablesByPath: ReadonlyMap<string, Table>, lastByRow: Map<string, number>): Numbers => {
  const keyOf = ({ resource, property, year }: NumberRow): string =>
    JSON.stringify([resource.path, property, year]);
  return {
    lastOf: async (row) => {
      const { resource, property, number, year } = row;
      const shown = itemsIn(tablesByPath, resource.path).map((item) => textAt(item, property));
      return lastByRow.get(keyOf(row)) ?? highestNumberOf(number, shown, year);
    },
    keep: async (row, last) => {
      lastByRow.set(keyOf(row), last);
    },
  };
};

/** Does the work, and puts back the rows of the tables and the numbers if it fails. Nobody else writes them meanwhile. */
const undoneOnFailure = async <Answer>(
  tables: readonly Table[],
  lastByRow: Map<string, number>,
  work: () => Promise<Answer>,
): Promise<Answer> => {
  const rowsBefore = tables.map(({ rowsById }): readonly [Map<string, Row>, Map<string, Row>] => [
    rowsById,
    new Map(rowsById),
  ]);
  const numbersBefore = new Map(lastByRow);
  try {
    return await work();
  } catch (failure) {
    for (const [rowsById, before] of rowsBefore) {
      putBack(rowsById, before);
    }
    putBack(lastByRow, numbersBefore);
    throw failure;
  }
};

const putBack = <Value>(values: Map<string, Value>, before: ReadonlyMap<string, Value>): void => {
  values.clear();
  for (const [key, value] of before) {
    values.set(key, value);
  }
};

const neighboursIn = (
  resources: ReadonlyMap<string, Resource>,
  tablesByPath: ReadonlyMap<string, Table>,
  storesByPath: ReadonlyMap<string, Store>,
): Neighbours => {
  const lastByRow = new Map<string, number>();
  const underWay = new AsyncLocalStorage<true>();
  let last: Promise<unknown> = Promise.resolve();
  const alone: Neighbours["alone"] = (work) => {
    if (underWay.getStore() === true) {
      return work();
    }
    const mine = last.then(() => underWay.run(true, work));
    // The next one waits for the end of this one, whatever comes of it.
    last = mine.catch(() => undefined);
    return mine;
  };
  return {
    alone,
    transact: (path, work) => {
      const files = fileLinksOf(resources).filter(({ to }) => to === path);
      const changed = [path, ...files.map(({ from }) => from)];
      const told = changed.flatMap((one) => historiesOf(resources, one).map((history) => history.path));
      const tables = [...changed, ...told].flatMap((one) => tablesByPath.get(one) ?? []);
      return alone(() => undoneOnFailure(tables, lastByRow, work));
    },
    ask: async (question) => answerIn(itemsIn(tablesByPath, question.of), question),
    has: async (path, id) => tablesByPath.get(path)?.rowsById.has(id) === true,
    isNamed: async ({ from, property, to }, id) =>
      [...(tablesByPath.get(from)?.rowsById ?? [])].some(
        ([other, { item }]) =>
          Object.hasOwn(item, property) && textAt(item, property) === id && !(from === to && other === id),
      ),
    removeNaming: async ({ from, property }, id, person) => {
      const named = itemsIn(tablesByPath, from).filter((item) => memberOf(item, property) === id);
      for (const item of named) {
        await storesByPath.get(from)?.delete(textAt(item, "id"), undefined, person);
      }
    },
    numbers: numbersIn(tablesByPath, lastByRow),
    add: async (path, entry) => tablesByPath.get(path)?.insert(entry),
  };
};

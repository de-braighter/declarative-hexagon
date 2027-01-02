import { AsyncLocalStorage } from "node:async_hooks";
import {
  highestNumberOf,
  historiesOf,
  itemReferencesOf,
  type JsonObject,
  type Resource,
  relatedPathsOf,
  storedResourceOf,
  textAt,
} from "@de-braighter/hexagon-core";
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
  const references = itemReferencesOf(resources);
  const relatedPaths = relatedPathsOf(resources);
  const tablesByPath = new Map<string, Table>();
  const neighbours = neighboursIn(resources, tablesByPath);
  return (resource) => {
    const { groups } = resource;
    if (groups !== undefined) {
      return groupedStoreOf(resource, groups, () => itemsIn(tablesByPath, groups.of));
    }
    const stored = storedResourceOf(resource);
    const table = tableOf(stored);
    tablesByPath.set(resource.path, table);
    const store = memoryStoreOf(stored, table);
    const isRelated = relatedPaths.has(resource.path);
    const related = relatedStoreOf(
      resource,
      store,
      references,
      historiesOf(resources, resource.path),
      neighbours,
      isRelated,
    );
    return totalledStoreOf(resource, related, neighbours.ask);
  };
};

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
      const written = [path, ...historiesOf(resources, path).map((history) => history.path)];
      const tables = written.flatMap((one) => tablesByPath.get(one) ?? []);
      return alone(() => undoneOnFailure(tables, lastByRow, work));
    },
    ask: async (question) => answerIn(itemsIn(tablesByPath, question.of), question),
    has: async (path, id) => tablesByPath.get(path)?.rowsById.has(id) === true,
    isNamed: async ({ from, property, to }, id) =>
      [...(tablesByPath.get(from)?.rowsById ?? [])].some(
        ([other, { item }]) =>
          Object.hasOwn(item, property) && textAt(item, property) === id && !(from === to && other === id),
      ),
    numbers: numbersIn(tablesByPath, lastByRow),
    add: async (path, entry) => tablesByPath.get(path)?.insert(entry),
  };
};

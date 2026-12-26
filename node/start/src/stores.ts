import type { ReadApplication, Resource } from "@de-braighter/hexagon-core";
import { memoryStoreOf, type Store } from "@de-braighter/hexagon-flow";
import type { Postbox } from "@de-braighter/hexagon-messages";
import {
  type Database,
  DatabaseKind,
  type OwnTables,
  type PostgresAddress,
  type PreparedTables,
  partAddressOf,
  prepareTables,
  sqlPostboxOf,
  sqlStoreOf,
} from "@de-braighter/hexagon-sql";
import { migrationsFileOf } from "./migrations-file.ts";

/** The store of each resource of each file, by the name of the part, "" for the application itself. */
export interface Stores {
  storeOf(part: string, resource: Resource): Store;
  /** Where a part keeps its messages beside its items, or undefined where the items live in memory. */
  postboxOf(part: string): Postbox | undefined;
  /** Whether the tables are still those of the start. */
  isCurrent(): boolean;
  close(): Promise<void>;
}

/** The tables of one file of the application, prepared and not yet kept. */
interface PreparedPart {
  readonly part: string;
  readonly tables: PreparedTables;
}

/** What the preparation of every file has found so far. */
interface Preparation {
  readonly prepared: PreparedPart[];
  readonly problems: string[];
}

/**
 * The stores of the resources: in memory, or in their tables, which the start prepares first. Every part keeps its
 * own tables in a schema of its own, and every part is prepared before the first one is kept, as in the Java build:
 * so all problems come at once, and a part with a problem leaves no other one changed.
 */
export const storesOf = async (
  weaveFile: string,
  application: ReadApplication,
  database: Database,
  says: (line: string) => void,
): Promise<Stores> => {
  if (database.kind === DatabaseKind.memory) {
    return {
      storeOf: (_part, resource) => memoryStoreOf(resource),
      postboxOf: () => undefined,
      isCurrent: () => true,
      close: async () => undefined,
    };
  }
  const preparation: Preparation = { prepared: [], problems: [] };
  try {
    await prepareFile(application, database.address, says, preparation);
  } catch (error) {
    await abandonAll(preparation.prepared);
    throw error;
  }
  if (preparation.problems.length > 0) {
    await abandonAll(preparation.prepared);
    // The files may be right and the data in the way, so this is no Raised of the files.
    throw new Error(`${weaveFile}:\n${preparation.problems.map((one) => `- ${one}`).join("\n")}`);
  }
  return sqlStoresOf(await keptOf(preparation.prepared));
};

/** The file first, then its parts by their names, always in the same order, so that two starts do not wait for each other. */
const prepareFile = async (
  application: ReadApplication,
  address: PostgresAddress,
  says: (line: string) => void,
  preparation: Preparation,
): Promise<void> => {
  const resources = [...application.declarations.resources.values()];
  if (resources.length > 0) {
    const part = application.name;
    const own = part === "" ? address : await partAddressOf(address, part, says);
    const tablesOrProblems = await prepareTables(own, resources, migrationsFileOf(application), says);
    if ("commit" in tablesOrProblems) {
      preparation.prepared.push({ part, tables: tablesOrProblems });
    } else {
      const where = part === "" ? "" : `in part ${part}: `;
      preparation.problems.push(...tablesOrProblems.map((problem) => where + problem));
    }
  }
  for (const name of [...application.parts.keys()].sort()) {
    const part = application.parts.get(name);
    if (part !== undefined) {
      await prepareFile(part, address, says, preparation);
    }
  }
};

/** Keeps what every file has prepared; if one cannot keep it, the others end too. */
const keptOf = async (prepared: readonly PreparedPart[]): Promise<ReadonlyMap<string, OwnTables>> => {
  const tablesByPart = new Map<string, OwnTables>();
  try {
    for (const { part, tables } of prepared) {
      tablesByPart.set(part, await tables.commit());
    }
  } catch (error) {
    await Promise.all([...tablesByPart.values()].map((tables) => tables.close()));
    await abandonAll(prepared.filter(({ part }) => !tablesByPart.has(part)));
    throw error;
  }
  return tablesByPart;
};

const abandonAll = async (prepared: readonly PreparedPart[]): Promise<void> => {
  await Promise.all(prepared.map(({ tables }) => tables.abandon()));
};

const sqlStoresOf = (tablesByPart: ReadonlyMap<string, OwnTables>): Stores => ({
  storeOf: (part, resource) => {
    const tables = tablesByPart.get(part);
    if (tables === undefined) {
      throw new Error(`The part '${part}' has no tables, though it has resources`);
    }
    return sqlStoreOf(resource, tables.connections.query);
  },
  postboxOf: (part) => {
    const tables = tablesByPart.get(part);
    return tables === undefined ? undefined : sqlPostboxOf(tables.connections);
  },
  isCurrent: () => [...tablesByPart.values()].every((tables) => tables.isCurrent()),
  close: async () => {
    await Promise.all([...tablesByPart.values()].map((tables) => tables.close()));
  },
});

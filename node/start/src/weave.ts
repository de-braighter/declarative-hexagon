import {
  applicationOf,
  describeApplication,
  type ReadApplication,
  type Resource,
  raiseClaims,
} from "@de-braighter/hexagon-core";
import { memoryStoreOf, type Store } from "@de-braighter/hexagon-flow";
import type { Broker } from "@de-braighter/hexagon-messages";
import type { Served, ServedPlace } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import { type Database, DatabaseKind, prepareOwnTables, sqlStoreOf } from "@de-braighter/hexagon-sql";
import { checkApplication, raise } from "./checked-application.ts";
import { type Code, NO_CODE } from "./code.ts";
import { servedPlaceOf } from "./served-place.ts";

/** What this build serves over HTTP of a weave file: its resources by path, its parts by place, and what ends it. */
export interface ServedApplication extends ServedPlace {
  readonly servedByPath: ReadonlyMap<string, Served>;
  /** The calls that exist inside and that the whole application does not offer to the outside. */
  readonly hiddenCalls: ReadonlySet<string>;
  close(): Promise<void>;
}

/** The store of each resource: in memory, or in a table of the database. */
type StoreOf = (resource: Resource) => Store;

/**
 * The resources of a weave file and of the files it is made of, each with its parts: REST, messages, the use cases
 * with their hooks, and a store. Raises the problems of the files, and refuses what this build cannot serve yet.
 */
export const servedApplicationOf = async (
  weaveFile: string,
  broker: Broker,
  database: Database,
  says: (line: string) => void,
  code: Code = NO_CODE,
): Promise<ServedApplication> => {
  const application = applicationOf(weaveFile, "", [], compileRules);
  raiseClaims(application, weaveFile);
  // As in Java, the description judges the files only once each of them reads without a problem of its own.
  const description = isSound(application)
    ? describeApplication(application, weaveFile, compileRules)
    : undefined;
  checkApplication(application, code, database);
  const resources = [...application.declarations.resources.values()];
  const stores = await storesOf(weaveFile, resources, database, says);
  const served = servedPlaceOf(application, new Map(), { broker, storeOf: stores.storeOf, code });
  return { ...served, hiddenCalls: description?.hidden ?? new Set(), close: stores.close };
};

const isSound = (application: ReadApplication): boolean =>
  application.declarations.problems.length === 0 && [...application.parts.values()].every(isSound);

/** The stores of the resources: in memory, or in their tables, which the start prepares first. */
const storesOf = async (
  weaveFile: string,
  resources: readonly Resource[],
  database: Database,
  says: (line: string) => void,
): Promise<{ readonly storeOf: StoreOf; close(): Promise<void> }> => {
  if (database.kind === DatabaseKind.memory) {
    return { storeOf: memoryStoreOf, close: async () => undefined };
  }
  const tablesOrProblems = await prepareOwnTables(database.address, resources, says);
  if (!("connections" in tablesOrProblems)) {
    raise(weaveFile, tablesOrProblems);
    throw new Error("A start with problems has raised them");
  }
  return {
    storeOf: (resource) => sqlStoreOf(resource, tablesOrProblems.connections.query),
    close: () => tablesOrProblems.close(),
  };
};

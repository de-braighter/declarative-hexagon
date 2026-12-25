import {
  applicationOf,
  DefaultPart,
  describe,
  type ReadApplication,
  type Resource,
} from "@de-braighter/hexagon-core";
import { memoryStoreOf, type Part, type Store, useCasesOf } from "@de-braighter/hexagon-flow";
import { type Broker, type Messaging, receiveMessages, sendingOf } from "@de-braighter/hexagon-messages";
import { checkOf, Judged, restDelegateOf, type Served } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import {
  columnTypeProblemsOf,
  type Database,
  DatabaseKind,
  prepareOwnTables,
  sqlStoreOf,
} from "@de-braighter/hexagon-sql";
import { type Code, NO_CODE } from "./code.ts";
import { hookRefusalsOf } from "./hook-problems.ts";
import { formatRefusalsOf, nestedRefusalsOf, startProblemsOf } from "./start-problems.ts";

/** The resources of the weave file that this build serves over HTTP, by path, and what ends it. */
export interface ServedApplication {
  readonly servedByPath: ReadonlyMap<string, Served>;
  close(): Promise<void>;
}

/** The store of each resource: in memory, or in a table of the database. */
type StoreOf = (resource: Resource) => Store;

/**
 * The resources of a weave file, each with its parts: REST, messages, the use cases with their hooks, and a store.
 * Raises the problems of the files, and refuses what this build cannot serve yet, so nobody takes it for the whole.
 */
export const servedApplicationOf = async (
  weaveFile: string,
  broker: Broker,
  database: Database,
  says: (line: string) => void,
  code: Code = NO_CODE,
): Promise<ServedApplication> => {
  describe(weaveFile, compileRules);
  const application = applicationOf(weaveFile, "", [], compileRules);
  const resources = [...application.declarations.resources.values()];
  const problems = startProblemsOf(resources, code.hooksByName);
  raise(weaveFile, problems.length > 0 ? problems : columnTypeProblemsOf(resources));
  const refusals = refusalsOf(application);
  if (refusals.length > 0) {
    throw new Error(
      `${weaveFile}: the Node.js build cannot serve this yet:\n${refusals.map((one) => `- ${one}`).join("\n")}`,
    );
  }
  const stores = await storesOf(weaveFile, resources, database, says);
  const servedByPath = new Map<string, Served>();
  const messaging: Messaging = {
    channels: application.declarations.channels,
    broker,
    // A message is judged as the body of a request is.
    schemaCheckOf: (schema) => checkOf(schema, Judged.body),
  };
  for (const resource of application.declarations.resources.values()) {
    const useCases = servedUseCasesOf(resource, stores.storeOf(resource), messaging, code);
    receiveMessages(resource, useCases, messaging);
    if (resource.http) {
      servedByPath.set(resource.path, { resource, adapter: restDelegateOf(resource, useCases) });
    }
  }
  return { servedByPath, close: stores.close };
};

const raise = (weaveFile: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new Error(`${weaveFile}:\n${problems.map((one) => `- ${one}`).join("\n")}`);
  }
};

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

/** The use cases of CRUD and of the actions over the store, and after them the messages that the resource sends. */
const servedUseCasesOf = (resource: Resource, kept: Store, messaging: Messaging, code: Code): Part => {
  const useCases = useCasesOf(resource, kept, code.hooksByName);
  return resource.send.size === 0 ? useCases : sendingOf(resource, useCases, messaging);
};

const refusalsOf = (application: ReadApplication): readonly string[] => [
  ...(application.parts.size > 0 ? ["parts of other weave files"] : []),
  ...(application.declarations.ui === undefined ? [] : ["pages"]),
  ...(application.declarations.migrations === undefined ? [] : ["migrations of the tables"]),
  ...[...application.declarations.resources.values()].flatMap(resourceRefusalsOf),
];

const resourceRefusalsOf = (resource: Resource): readonly string[] => [
  ...(isDefault(resource) ? [] : [`${resource.path}: parts other than rest, crud and sql`]),
  ...hookRefusalsOf(resource),
  ...nestedRefusalsOf(resource),
  ...formatRefusalsOf(resource),
];

const isDefault = (resource: Resource): boolean =>
  resource.parts.driving === DefaultPart.driving &&
  resource.parts.usecase === DefaultPart.usecase &&
  resource.parts.driven === DefaultPart.driven;

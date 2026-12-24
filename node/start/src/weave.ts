import {
  applicationOf,
  DefaultPart,
  describe,
  type ReadApplication,
  type Resource,
} from "@de-braighter/hexagon-core";
import { crudOf, memoryStoreOf, type Part } from "@de-braighter/hexagon-flow";
import {
  type Broker,
  checkingStoreOf,
  type Messaging,
  receiveMessages,
  sendingOf,
} from "@de-braighter/hexagon-messages";
import { checkOf, Judged, restDelegateOf, type Served } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import { formatRefusalsOf, nestedRefusalsOf, startProblemsOf } from "./start-problems.ts";

/** The resources of the weave file that this build serves over HTTP, by path. */
export interface ServedApplication {
  readonly servedByPath: ReadonlyMap<string, Served>;
}

/**
 * The resources of a weave file, each with its parts: REST, messages, the use cases of CRUD and a store in memory.
 * Raises the problems of the files, and refuses what this build cannot serve yet, so nobody takes it for the whole.
 */
export const servedApplicationOf = (weaveFile: string, broker: Broker): ServedApplication => {
  describe(weaveFile, compileRules);
  const application = applicationOf(weaveFile, "", [], compileRules);
  const problems = startProblemsOf([...application.declarations.resources.values()]);
  if (problems.length > 0) {
    throw new Error(`${weaveFile}:\n${problems.map((one) => `- ${one}`).join("\n")}`);
  }
  const refusals = refusalsOf(application);
  if (refusals.length > 0) {
    throw new Error(
      `${weaveFile}: the Node.js build cannot serve this yet:\n${refusals.map((one) => `- ${one}`).join("\n")}`,
    );
  }
  const servedByPath = new Map<string, Served>();
  const messaging: Messaging = {
    channels: application.declarations.channels,
    broker,
    // A message is judged as the body of a request is.
    schemaCheckOf: (schema) => checkOf(schema, Judged.body),
  };
  for (const resource of application.declarations.resources.values()) {
    const useCases = useCasesOf(resource, messaging);
    receiveMessages(resource, useCases, messaging);
    if (resource.http) {
      servedByPath.set(resource.path, { resource, adapter: restDelegateOf(resource, useCases) });
    }
  }
  return { servedByPath };
};

/** The use cases of CRUD over a store in memory, and after them the messages that the resource sends. */
const useCasesOf = (resource: Resource, messaging: Messaging): Part => {
  if (resource.send.size === 0) {
    return crudOf(resource, memoryStoreOf(resource));
  }
  const store = checkingStoreOf(resource, memoryStoreOf(resource), messaging);
  return sendingOf(resource, crudOf(resource, store), messaging);
};

const refusalsOf = (application: ReadApplication): readonly string[] => [
  ...(application.parts.size > 0 ? ["parts of other weave files"] : []),
  ...(application.declarations.ui === undefined ? [] : ["pages"]),
  ...[...application.declarations.resources.values()].flatMap(resourceRefusalsOf),
];

const resourceRefusalsOf = (resource: Resource): readonly string[] => [
  ...(isDefault(resource) ? [] : [`${resource.path}: parts other than rest, crud and sql`]),
  ...(resource.actions.size > 0 ? [`${resource.path}: actions`] : []),
  ...(resource.hookNames.size > 0 ? [`${resource.path}: hooks`] : []),
  ...(resource.ruleBindings.size > 0 ? [`${resource.path}: rule bindings`] : []),
  ...nestedRefusalsOf(resource),
  ...formatRefusalsOf(resource),
];

const isDefault = (resource: Resource): boolean =>
  resource.parts.driving === DefaultPart.driving &&
  resource.parts.usecase === DefaultPart.usecase &&
  resource.parts.driven === DefaultPart.driven;

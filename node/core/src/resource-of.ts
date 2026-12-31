import { QUERY_HOOK } from "./hook-point.ts";
import { checkInput } from "./input-checks.ts";
import { memberOf } from "./json.ts";
import {
  type Action,
  DefaultPart,
  lastSegmentOf,
  type Parts,
  REVISION_COLUMN,
  type Resource,
  type RuleBinding,
  snakeCaseOf,
} from "./resource.ts";
import {
  checkActions,
  checkHooks,
  checkReceive,
  type ResourceReading,
  reachedEntryOf,
  sendOf,
} from "./resource-checks.ts";
import type { Rules } from "./rules-port.ts";
import { searchProblemOf } from "./search-parameters.ts";
import type { Delegates, Special } from "./weave-file.ts";

const PLAIN_NAME = /^[A-Za-z_][A-Za-z0-9_]*$/;

/** The parts of a resource: its own, else the weave file's, else the defaults. */
export const partsOf = (special: Special, defaults: Delegates | undefined): Parts => ({
  driving: special.driving ?? defaults?.driving ?? DefaultPart.driving,
  usecase: special.usecase ?? defaults?.usecase ?? DefaultPart.usecase,
  driven: special.driven ?? defaults?.driven ?? DefaultPart.driven,
});

const isDefaultFlow = (parts: Parts): boolean =>
  parts.driving === DefaultPart.driving && parts.usecase === DefaultPart.usecase;

/** The resource of a path, with every problem of how the contract and the weave file fit together. */
export const resourceOf = (reading: ResourceReading, rules: Rules): Resource => {
  const { path, entry, special, parts, problems } = reading;
  const isSql = parts.driven === DefaultPart.driven;
  checkResource(reading, isSql);
  const actions = actionsOf(reading);
  const ruleBindings = ruleBindingsOf(reading, rules, actions);
  const columns = new Map(
    [...entry.properties.keys()].map((name) => [name, special.columns.get(name) ?? snakeCaseOf(name)]),
  );
  const table = special.table ?? snakeCaseOf(lastSegmentOf(path));
  if (isSql) {
    checkNames(reading, table, columns);
  }
  const isRevised =
    entry.versioning.answered ||
    [...ruleBindings.values()].some((binding) => binding.usesStored || binding.outputs.size > 0);
  if (isRevised && [...columns.values()].some((column) => column.toLowerCase() === REVISION_COLUMN)) {
    problems.push(`${path}: column '${REVISION_COLUMN}' is reserved for the revision of an item`);
  }
  return {
    path,
    name: entry.name,
    http: reading.http,
    operations: entry.operations,
    schema: entry.schema,
    properties: entry.properties,
    parameters: entry.parameters,
    countsTotal: entry.countsTotal,
    versioning: entry.versioning,
    accesses: entry.accesses,
    words: entry.words,
    documentTypes: entry.documentTypes,
    parts,
    table,
    columns,
    references: special.references,
    ...(special.state === undefined ? {} : { state: special.state }),
    actions,
    receive: special.receive,
    required: special.required,
    send: sendOf(reading),
    hookNames: special.hooks,
    ruleBindings,
  };
};

/** How the weave file and the contract of one resource fit together, apart from its actions' inputs and rules. */
const checkResource = (reading: ResourceReading, isSql: boolean): void => {
  const { path, entry, special, parts, problems } = reading;
  for (const property of special.columns.keys()) {
    if (!entry.properties.has(property)) {
      problems.push(`${path}: columns: the contract has no property '${property}'`);
    }
  }
  if (!isSql && (special.table !== undefined || special.columns.size > 0)) {
    problems.push(`${path}: table and columns have no effect with driven adapter '${parts.driven}'`);
  }
  checkHooks(reading);
  checkParameters(reading, isSql);
  checkActions(reading);
  checkReceive(reading);
  // Parts of the application's own might drop the condition without a word.
  if (entry.versioning.expected && !isDefaultFlow(parts)) {
    problems.push(
      `${path}: If-Match needs the driving adapter '${DefaultPart.driving}' and the use case '${DefaultPart.usecase}'`,
    );
  }
};

/** Without handwritten code in between, the default has to understand every parameter. */
const checkParameters = (reading: ResourceReading, isSql: boolean): void => {
  const hooks = [...reading.special.hooks.keys()];
  if (
    !isSql ||
    !isDefaultFlow(reading.parts) ||
    hooks.some((key) => key === QUERY_HOOK || key.endsWith("beforeList"))
  ) {
    return;
  }
  for (const [name, parameter] of reading.entry.parameters) {
    const problem = searchProblemOf(name, memberOf(parameter, "schema"), reading.entry.properties);
    if (problem !== undefined) {
      reading.problems.push(`${reading.path}: parameter '${name}' ${problem}`);
    }
  }
};

const actionsOf = (reading: ResourceReading): ReadonlyMap<string, Action> => {
  const actions = new Map<string, Action>();
  for (const [action, transition] of reading.special.actions) {
    const input = reading.entry.inputs.get(action);
    actions.set(action, input === undefined ? transition : { ...transition, input });
    checkInput(reading, action, transition, input?.properties ?? new Map());
  }
  return actions;
};

const ruleBindingsOf = (
  reading: ResourceReading,
  rules: Rules,
  actions: ReadonlyMap<string, Action>,
): ReadonlyMap<string, RuleBinding> => {
  const { special } = reading;
  const bound = rules.bind(
    reachedEntryOf(reading),
    reading.parts,
    special.hooks,
    special.ruleBindings,
    special.state,
    actions,
    { path: reading.path, references: special.references, entries: reading.keptEntries },
  );
  if ("problem" in bound) {
    reading.problems.push(`${reading.path}: ${bound.problem}`);
    return new Map();
  }
  for (const binding of bound.bindings.values()) {
    for (const [action, transition] of actions) {
      for (const property of [...transition.set.keys()].filter((name) => binding.outputs.has(name))) {
        reading.problems.push(
          `${reading.path}: action '${action}': set: '${property}' already gets its value from the rule '${binding.name}'`,
        );
      }
    }
  }
  return bound.bindings;
};

/** Names cannot be bound as parameters of a statement, so only plain identifiers are accepted. */
const checkNames = (reading: ResourceReading, table: string, columns: ReadonlyMap<string, string>): void => {
  for (const name of [table, ...columns.values()].filter((candidate) => !PLAIN_NAME.test(candidate))) {
    reading.problems.push(`${reading.path}: '${name}' is not a valid table or column name`);
  }
  if (new Set(columns.values()).size < columns.size) {
    reading.problems.push(`${reading.path}: two properties share a column`);
  }
};

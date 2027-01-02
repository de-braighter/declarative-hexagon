import type { Entry } from "./contract-entry.ts";
import { filesOf } from "./file-checks.ts";
import { groupsOf } from "./group-checks.ts";
import { historyOf } from "./history-checks.ts";
import { QUERY_HOOK } from "./hook-point.ts";
import { memberOf } from "./json.ts";
import { checkNames } from "./name-checks.ts";
import { numbersOf } from "./numbers.ts";
import { ownOf } from "./own.ts";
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
import { actionsOf } from "./resource-actions.ts";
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
import { seenOf } from "./seen.ts";
import type { Delegates, Special } from "./special.ts";
import { togetherProblemsOf } from "./together.ts";
import { storedEntryOf, totalsOf } from "./totals.ts";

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
  const { path, entry, special, parts } = reading;
  const stored = storedEntryOf(entry, special);
  checkResource(reading, stored, parts.driven === DefaultPart.driven);
  const actions = actionsOf(reading, stored);
  const ruleBindings = ruleBindingsOf({ ...reading, entry: stored }, rules, actions);
  const totals = totalsOf(reading, stored, rules, actions);
  const numbers = numbersOf({ ...reading, stored, ruleBindings });
  const own = ownOf({ ...reading, stored, ruleBindings });
  const table = special.table ?? snakeCaseOf(lastSegmentOf(path));
  const columns = columnsOf(stored, special);
  checkColumns(reading, table, columns, isRevised(entry, ruleBindings));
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
    totals,
    numbers,
    ...own,
    seen: seenOf(reading),
    ...madeOf(reading, rules, actions),
    ...(special.state === undefined ? {} : { state: special.state }),
    actions,
    receive: special.receive,
    required: special.required,
    send: sendOf(reading),
    hookNames: special.hooks,
    ruleBindings,
  };
};

/** What the items are where they are none of their own: groups of other items, the changes of them, or their files. */
const madeOf = (
  reading: ResourceReading,
  rules: Rules,
  actions: Resource["actions"],
): Pick<Resource, "groups" | "history" | "files"> => ({
  ...groupsOf(reading, rules, actions),
  ...historyOf(reading),
  ...filesOf(reading),
});

const isRevised = (entry: Entry, ruleBindings: ReadonlyMap<string, RuleBinding>): boolean =>
  entry.versioning.answered ||
  [...ruleBindings.values()].some((binding) => binding.usesStored || binding.outputs.size > 0);

const columnsOf = (stored: Entry, special: Special): ReadonlyMap<string, string> =>
  new Map(
    [...stored.properties.keys()].map((name) => [name, special.columns.get(name) ?? snakeCaseOf(name)]),
  );

const checkColumns = (
  reading: ResourceReading,
  table: string,
  columns: ReadonlyMap<string, string>,
  isRevised: boolean,
): void => {
  if (reading.parts.driven === DefaultPart.driven) {
    checkNames(reading, table, columns);
  }
  if (isRevised && [...columns.values()].some((column) => column.toLowerCase() === REVISION_COLUMN)) {
    reading.problems.push(
      `${reading.path}: column '${REVISION_COLUMN}' is reserved for the revision of an item`,
    );
  }
};

/** How the weave file and the contract of one resource fit together, apart from its actions' inputs and rules. */
const checkResource = (reading: ResourceReading, stored: Entry, isSql: boolean): void => {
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
  // A store finds and sorts by what it keeps, which a total is not.
  checkParameters({ ...reading, entry: stored }, isSql);
  checkActions(reading);
  checkReceive(reading);
  // Parts of the application's own might drop the condition without a word.
  if (entry.versioning.expected && !isDefaultFlow(parts)) {
    problems.push(
      `${path}: If-Match needs the driving adapter '${DefaultPart.driving}' and the use case '${DefaultPart.usecase}'`,
    );
  }
  problems.push(...togetherProblemsOf(path, parts, entry.togethers));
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

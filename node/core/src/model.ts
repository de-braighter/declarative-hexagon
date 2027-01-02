import type { Access } from "./access.ts";
import { admittedTextOf } from "./admitted.ts";
import type { Channel } from "./channels.ts";
import type { Declarations } from "./declarations.ts";
import { dueTextOf } from "./due.ts";
import { type Groups, keyTextOf } from "./groups.ts";
import type { History } from "./history.ts";
import type { ItemFiles } from "./item-files.ts";
import type { Json, JsonObject } from "./json.ts";
import type { Paths } from "./paths.ts";
import type { Action, Resource, RuleBinding } from "./resource.ts";

/**
 * The declarations as JSON, in the form that conformance/declarations/ holds them, so that every build can be
 * compared with the same answer.
 *
 * @param home the folder of the weave file, against which the paths of other files are written
 */
export const modelOf = (declarations: Declarations, home: string): JsonObject => {
  const { paths } = declarations.files;
  return {
    title: declarations.title ?? null,
    ui: relativeOf(paths, home, declarations.ui),
    documents: relativeOf(paths, home, declarations.documents),
    parts: Object.fromEntries(
      [...declarations.parts].map(([name, part]) => [
        name,
        { use: relativeOf(paths, home, part.weaveFile), at: part.at ?? null },
      ]),
    ),
    hide: sortedTexts(declarations.hide),
    required: sortedObjectOf(
      new Map([...declarations.required].map(([path, byAddress]) => [path, sortedObjectOf(byAddress)])),
    ),
    channels: sortedObjectOf(
      new Map([...declarations.channels].map(([address, channel]) => [address, channelOf(channel)])),
    ),
    resources: sortedObjectOf(
      new Map([...declarations.resources].map(([path, resource]) => [path, resourceOf(resource)])),
    ),
  };
};

const relativeOf = (paths: Paths, home: string, file: string | undefined): string | null =>
  file === undefined ? null : paths.relative(home, file);

const sortedObjectOf = (values: ReadonlyMap<string, Json>): JsonObject =>
  Object.fromEntries([...values].sort(([first], [second]) => (first < second ? -1 : 1)));

const sortedTexts = (values: Iterable<string>): readonly string[] => [...values].sort();

const channelOf = (channel: Channel): JsonObject => ({
  receive: channel.receive,
  send: channel.send,
  payload: channel.payload,
});

const resourceOf = (resource: Resource): JsonObject => ({
  name: resource.name,
  http: resource.http,
  operations: sortedTexts(resource.operations.values().map((operation) => operation.name)),
  schema: resource.schema,
  properties: sortedTexts(resource.properties.keys()),
  parameters: sortedObjectOf(resource.parameters),
  countsTotal: resource.countsTotal,
  versioning: { answered: resource.versioning.answered, expected: resource.versioning.expected },
  access: sortedObjectOf(new Map([...resource.accesses].map(([name, access]) => [name, accessOf(access)]))),
  delegates: {
    driving: resource.parts.driving,
    usecase: resource.parts.usecase,
    driven: resource.parts.driven,
  },
  table: resource.table,
  columns: sortedObjectOf(resource.columns),
  ...(resource.references.size === 0 ? {} : { references: sortedObjectOf(resource.references) }),
  ...(resource.totals.size === 0
    ? {}
    : {
        totals: sortedObjectOf(
          new Map([...resource.totals].map(([name, total]) => [name, total.description])),
        ),
      }),
  ...(resource.numbers.size === 0
    ? {}
    : {
        numbers: sortedObjectOf(
          new Map([...resource.numbers].map(([name, number]) => [name, number.description])),
        ),
      }),
  ...(resource.groups === undefined ? {} : { groups: groupsTextOf(resource.groups) }),
  ...(resource.history === undefined ? {} : { history: historyTextOf(resource.history) }),
  ...(resource.files === undefined ? {} : { files: filesTextOf(resource.files) }),
  ...personsOf(resource),
  state: resource.state ?? null,
  actions: sortedObjectOf(new Map([...resource.actions].map(([name, action]) => [name, actionOf(action)]))),
  receive: sortedObjectOf(resource.receive),
  send: sortedObjectOf(resource.send),
  hooks: sortedObjectOf(resource.hookNames),
  ruleBindings: sortedObjectOf(
    new Map([...resource.ruleBindings].map(([name, binding]) => [name, ruleBindingOf(binding)])),
  ),
});

/** Whose the items are, and who sees what of them, where that is not the same for everybody. */
const personsOf = ({ own, seen }: Resource): JsonObject => ({
  ...(own === undefined ? {} : { own: own.description }),
  ...(seen.size === 0
    ? {}
    : { seen: sortedObjectOf(new Map([...seen].map(([name, who]) => [name, admittedTextOf(who)]))) }),
});

const groupsTextOf = ({ of, by, totals }: Groups): JsonObject => ({
  of,
  by: sortedObjectOf(new Map([...by].map(([name, key]) => [name, keyTextOf(key)]))),
  totals: sortedObjectOf(new Map([...totals].map(([name, total]) => [name, total.description]))),
});

const historyTextOf = ({ of, properties, values }: History): JsonObject => ({
  of,
  properties: sortedObjectOf(properties),
  values,
});

const filesTextOf = ({ of, properties, maxBytes }: ItemFiles): JsonObject => ({
  of,
  properties: sortedObjectOf(properties),
  maxBytes,
});

/** What a rule binding reads, permits by and stores, as the decision archive records it. */
const ruleBindingOf = (binding: RuleBinding): JsonObject => ({
  rule: binding.name,
  inputs: sortedObjectOf(binding.inputs),
  allow: binding.allow,
  outputs: sortedObjectOf(binding.paths),
  usesStored: binding.usesStored,
  ...(binding.refusal === undefined ? {} : { refusal: { ...binding.refusal } }),
});

const accessOf = (access: Access): JsonObject => ({
  open: access.isOpen,
  alternatives: access.alternatives.map((roles) => sortedTexts(roles)),
});

const actionOf = (action: Action): JsonObject => ({
  from: sortedTexts(action.from),
  to: action.to,
  set: sortedObjectOf(action.set),
  ...(action.due === undefined ? {} : { due: dueTextOf(action.due) }),
  ...(action.together === undefined
    ? {}
    : { together: { access: accessOf(action.together.access), most: action.together.most } }),
  input:
    action.input === undefined ? null : { required: action.input.isRequired, schema: action.input.schema },
});

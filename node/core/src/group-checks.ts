import type { Entry } from "./contract-entry.ts";
import type { GroupKey, GroupSpecification, Groups } from "./groups.ts";
import { elementTextsOf, isTrueAt, type Json, memberOf, membersOf, textAt } from "./json.ts";
import { Operations, segmentOf } from "./operation.ts";
import { type Action, DefaultPart, type Total } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import type { Rules } from "./rules-port.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { Special } from "./special.ts";

/** The kinds of values that a group can have in common. A decimal is none, since 1.5 and 1.50 are written apart. */
const KEY_TYPES: ReadonlySet<string> = new Set([SchemaType.string, SchemaType.integer, SchemaType.boolean]);

/** A group compares with fixed values only, since there is no item yet whose values it could take. */
const FIXED = /^context\./;

/** The groups of a resource, or nothing, and a problem for each thing that does not fit. */
export const groupsOf = (
  reading: ResourceReading,
  rules: Rules,
  actions: ReadonlyMap<string, Action>,
): { readonly groups?: Groups } => {
  const { path, special, keptEntries, entry } = reading;
  const { groups } = special;
  if (groups === undefined) {
    return {};
  }
  const source = keptEntries.get(groups.of);
  const problems = [
    ...surroundingProblemsOf(reading, special),
    ...(source === undefined
      ? [`${groups.of} is no resource of this file with the driven adapter '${DefaultPart.driven}'`]
      : [...groups.by].flatMap(([name, key]) =>
          namedOf(name, keyProblemOf(entry, name, key, source, groups.of)),
        )),
  ];
  const totals = new Map<string, Total>();
  for (const [name, specification] of source === undefined ? [] : groups.totals) {
    const found = totalOf(reading, rules, actions, groups, name, specification);
    if (typeof found === "string") {
      problems.push(...namedOf(name, found));
    } else {
      totals.set(name, found);
    }
  }
  reading.problems.push(...problems.map((problem) => `${path}: groups: ${problem}`));
  return problems.length === 0 ? { groups: { of: groups.of, by: groups.by, totals } } : {};
};

const namedOf = (name: string, problem: string | undefined): readonly string[] =>
  problem === undefined ? [] : [`'${name}': ${problem}`];

/** What the contract and the rest of the weave file say that a group cannot keep. */
const surroundingProblemsOf = ({ entry, parts }: ResourceReading, special: Special): readonly string[] => {
  const { groups } = special;
  const given = new Set(["id", ...(groups?.by.keys() ?? []), ...(groups?.totals.keys() ?? [])]);
  return [
    ...[...wordsBesideOf(special)].map((word) => `'${word}' has no effect beside groups`),
    ...(parts.driven === DefaultPart.driven ? [] : [`it needs the driven adapter '${DefaultPart.driven}'`]),
    ...[...entry.operations.values()]
      .filter(({ name }) => name !== Operations.list.name && name !== Operations.read.name)
      .map((operation) => `the contract offers '${segmentOf(operation)}', but nobody writes a group`),
    ...(entry.versioning.answered ? ["nobody writes a group, so it has no ETag"] : []),
    ...[...entry.properties.keys()]
      .filter((property) => !given.has(property))
      .map((property) => `'${property}' gets its value neither by 'by' nor by 'totals'`),
  ];
};

function* wordsBesideOf(special: Special): Generator<string> {
  if (special.table !== undefined) {
    yield "table";
  }
  if (special.state !== undefined) {
    yield "state";
  }
  const { columns, references, totals, numbers, actions, receive, send, ruleBindings } = special;
  const beside = { columns, references, totals, numbers, actions, receive, send, ruleBindings };
  for (const [word, { size }] of Object.entries(beside)) {
    if (size > 0) {
      yield word;
    }
  }
}

const keyProblemOf = (
  entry: Entry,
  name: string,
  { property, period }: GroupKey,
  source: Entry,
  of: string,
): string | undefined => {
  const schema = entry.properties.get(name);
  const asked = source.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (name === "id") {
    return "'id' names the group itself";
  }
  if (asked === undefined) {
    return `${of} has no property '${property}'`;
  }
  if (isTrueAt(asked, "writeOnly")) {
    return `nobody reads '${property}' of ${of}`;
  }
  if (period !== undefined && (typeOf(asked) !== SchemaType.string || textAt(asked, "format") !== "date")) {
    return `'${property}' of ${of} is no date`;
  }
  if (!KEY_TYPES.has(typeOf(asked))) {
    return `'${property}' of ${of} is no text, whole number or truth value`;
  }
  if (typeOf(schema) !== typeOf(asked)) {
    return `it has another type than '${property}' of ${of}`;
  }
  return isRequired(entry, name) && !isRequired(source, property)
    ? `the contract requires it, but an item of ${of} can lack '${property}'`
    : undefined;
};

const isRequired = ({ schema }: Entry, property: string): boolean =>
  elementTextsOf(memberOf(schema, "required")).includes(property);

/** The total of a group, or why it does not fit. */
const totalOf = (
  { path, entry, keptEntries }: ResourceReading,
  rules: Rules,
  actions: ReadonlyMap<string, Action>,
  { of, where, by }: GroupSpecification,
  name: string,
  specification: Json,
): Total | string => {
  const type = typeOf(entry.properties.get(name) ?? null);
  const summed = memberOf(specification, "sum");
  if (!entry.properties.has(name)) {
    return "the contract has no such property";
  }
  if (by.has(name)) {
    return "it stands under 'by' too";
  }
  if (type !== SchemaType.integer && type !== SchemaType.number) {
    return "the property is no number";
  }
  if (isTrueAt(keptEntries.get(of)?.properties.get(String(summed)) ?? null, "writeOnly")) {
    return `nobody reads '${String(summed)}' of ${of}`;
  }
  const open = sourcesOf(where).find((source) => !FIXED.test(source));
  if (open !== undefined) {
    return `source '${open}': a group compares with the context only`;
  }
  const asked: Json = {
    ...(summed === undefined ? { count: of } : { sum: summed, of }),
    ...(where === undefined ? {} : { where }),
  };
  const others = { path, references: new Map<string, string>(), entries: keptEntries };
  const found = rules.total(entry, asked, type, actions, others);
  return "problem" in found ? found.problem : found.total;
};

const sourcesOf = (where: Json | undefined): readonly string[] =>
  membersOf(where)
    .flatMap(([, wanted]) =>
      typeof wanted === "string" ? [wanted] : membersOf(wanted).map(([, one]) => String(one)),
    )
    .sort();

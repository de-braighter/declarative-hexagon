import type { Entry } from "./contract-entry.ts";
import { type History, HistoryWord } from "./history.ts";
import { elementTextsOf, isTrueAt, memberOf, textAt } from "./json.ts";
import { Operations, segmentOf } from "./operation.ts";
import { DefaultPart } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { Special } from "./special.ts";

/** Where nobody is signed in, and where nobody calls, there is no person to name. */
const PERSON_WORDS: readonly HistoryWord[] = [HistoryWord.by, HistoryWord.name];

/** The history that the items of a resource are, or nothing, and a problem for each thing that does not fit. */
export const historyOf = (reading: ResourceReading): { readonly history?: History } => {
  const { history } = reading.special;
  if (history === undefined) {
    return {};
  }
  const source = reading.keptEntries.get(history.of);
  const problems = [
    ...surroundingProblemsOf(reading, history),
    ...[...history.properties].flatMap(([word, property]) =>
      namedOf(property, wordProblemOf(reading.entry, word, property)),
    ),
    ...(source === undefined
      ? [`${history.of} is no resource of this file with the driven adapter '${DefaultPart.driven}'`]
      : history.values.flatMap((property) =>
          namedOf(property, valueProblemOf(reading.entry, property, source, history.of)),
        )),
  ];
  reading.problems.push(...problems.map((problem) => `${reading.path}: history: ${problem}`));
  return problems.length === 0 ? { history } : {};
};

const namedOf = (name: string, problem: string | undefined): readonly string[] =>
  problem === undefined ? [] : [`'${name}': ${problem}`];

/** What the contract and the rest of the weave file say that a history cannot keep. */
const surroundingProblemsOf = (
  { path, entry, parts, special }: ResourceReading,
  { of, properties, values }: History,
): readonly string[] => {
  const given = [...properties.values(), ...values];
  return [
    ...[...wordsBesideOf(special)].map((word) => `'${word}' has no effect beside a history`),
    ...(parts.driven === DefaultPart.driven ? [] : [`it needs the driven adapter '${DefaultPart.driven}'`]),
    ...(of === path ? ["it cannot tell of itself"] : []),
    ...[...entry.operations.values()]
      .filter(({ name }) => name !== Operations.list.name && name !== Operations.read.name)
      .map((operation) => `the contract offers '${segmentOf(operation)}', but nobody writes a history`),
    ...(entry.versioning.answered ? ["nobody changes an entry, so it has no ETag"] : []),
    ...[...new Set(given.filter((property, position) => given.indexOf(property) !== position))].map(
      (property) => `'${property}' is named twice`,
    ),
    ...[...entry.properties.keys()]
      .filter((property) => property !== "id" && !given.includes(property))
      .map((property) => `nothing gives '${property}' a value`),
  ];
};

function* wordsBesideOf(special: Special): Generator<string> {
  if (special.state !== undefined) {
    yield "state";
  }
  if (special.groups !== undefined) {
    yield "groups";
  }
  const { references, totals, numbers, actions, receive, send, ruleBindings } = special;
  const beside = { references, totals, numbers, actions, receive, send, ruleBindings };
  for (const [word, { size }] of Object.entries(beside)) {
    if (size > 0) {
      yield word;
    }
  }
}

const wordProblemOf = (entry: Entry, word: HistoryWord, property: string): string | undefined => {
  const schema = entry.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (property === "id") {
    return "'id' names the entry itself";
  }
  if (word === HistoryWord.changed) {
    return typeOf(schema) === SchemaType.array && typeOf(memberOf(schema, "items")) === SchemaType.string
      ? undefined
      : "it holds names, so it has to be a list of texts";
  }
  if (typeOf(schema) !== SchemaType.string) {
    return "the property is no text";
  }
  if (word === HistoryWord.at && textAt(schema, "format") !== "date-time") {
    return "it holds a time, so its format has to be date-time";
  }
  return PERSON_WORDS.includes(word) && isRequired(entry, property)
    ? "the contract requires it, but a change can happen without a person"
    : undefined;
};

const valueProblemOf = (entry: Entry, property: string, source: Entry, of: string): string | undefined => {
  const schema = entry.properties.get(property);
  const shown = source.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (property === "id") {
    return "'id' names the entry itself";
  }
  if (shown === undefined) {
    return `${of} stores no property '${property}'`;
  }
  if (isTrueAt(shown, "writeOnly")) {
    return `nobody reads '${property}' of ${of}`;
  }
  if (typeOf(schema) !== typeOf(shown)) {
    return `it has another type than '${property}' of ${of}`;
  }
  return isRequired(entry, property) && !isRequired(source, property)
    ? `the contract requires it, but an item of ${of} can lack '${property}'`
    : undefined;
};

const isRequired = ({ schema }: Entry, property: string): boolean =>
  elementTextsOf(memberOf(schema, "required")).includes(property);

import type { Entry } from "./contract-entry.ts";
import { FileWord, filePropertyOf, type ItemFiles } from "./item-files.ts";
import { elementTextsOf, isTrueAt, type Json, memberOf, textAt } from "./json.ts";
import { Operations, segmentOf } from "./operation.ts";
import { DefaultPart } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { Special } from "./special.ts";

/** What a caller gives with a new file, and what only the application knows. */
const GIVEN_WORDS: readonly FileWord[] = [FileWord.item, FileWord.content, FileWord.type];
const MADE_WORDS: readonly FileWord[] = [FileWord.size, FileWord.at];

/** A file is added, read and removed, and never changed. */
const OFFERED: ReadonlySet<string> = new Set(
  [Operations.list, Operations.read, Operations.create, Operations.delete].map(({ name }) => name),
);

/** The files that the items of a resource are, or nothing, and a problem for each thing that does not fit. */
export const filesOf = (reading: ResourceReading): { readonly files?: ItemFiles } => {
  const { files } = reading.special;
  if (files === undefined) {
    return {};
  }
  const problems = [
    ...surroundingProblemsOf(reading, files),
    ...[...files.properties].flatMap(([word, property]) => {
      const problem = wordProblemOf(reading.entry, word, property);
      return problem === undefined ? [] : [`'${property}': ${problem}`];
    }),
  ];
  reading.problems.push(...problems.map((problem) => `${reading.path}: files: ${problem}`));
  return problems.length === 0 ? { files } : {};
};

/** What the contract and the rest of the weave file say that does not go with files. */
const surroundingProblemsOf = (
  { path, entry, parts, special, keptEntries }: ResourceReading,
  files: ItemFiles,
): readonly string[] => {
  const given = [...files.properties.values()];
  const item = filePropertyOf(files, FileWord.item);
  const content = filePropertyOf(files, FileWord.content);
  return [
    ...wordsBesideOf(special).map((word) => `'${word}' has no effect beside files`),
    ...(parts.driven === DefaultPart.driven ? [] : [`they need the driven adapter '${DefaultPart.driven}'`]),
    ...(files.of === path ? ["a file is not at a file"] : []),
    ...(keptEntries.has(files.of)
      ? []
      : [`${files.of} is no resource of this file with the driven adapter '${DefaultPart.driven}'`]),
    ...[...entry.operations.values()]
      .filter(({ name }) => !OFFERED.has(name))
      .map((operation) => `the contract offers '${segmentOf(operation)}', but nobody changes a file`),
    ...(entry.versioning.answered ? ["nobody changes a file, so it has no ETag"] : []),
    ...[...new Set(given.filter((property, position) => given.indexOf(property) !== position))].map(
      (property) => `'${property}' is named twice`,
    ),
    ...(special.references.has(item) ? [`'${item}' already names the item, so it is no reference`] : []),
    ...(special.columns.has(content) ? [`'${content}' lies beside the item, so it has no column`] : []),
    ...typesProblemsOf(entry, filePropertyOf(files, FileWord.type)),
  ];
};

const wordsBesideOf = (special: Special): readonly string[] => {
  const { totals, numbers, actions, receive, send } = special;
  return [
    ...Object.entries({ state: special.state, groups: special.groups, history: special.history })
      .filter(([, said]) => said !== undefined)
      .map(([word]) => word),
    ...Object.entries({ totals, numbers, actions, receive, send })
      .filter(([, { size }]) => size > 0)
      .map(([word]) => word),
  ];
};

/** The contract names the types of the files twice: a caller may send these, and gets one of them back. */
const typesProblemsOf = (entry: Entry, property: string): readonly string[] => {
  const allowed = elementTextsOf(memberOf(entry.properties.get(property), "enum"));
  if (allowed.length === 0) {
    return [`'${property}': the contract has to list the media types that it allows, as an enum`];
  }
  if (!entry.operations.has(Operations.read)) {
    return ["the contract has to offer the reading of one item, which answers its content"];
  }
  const answered = entry.documentTypes;
  const isSame = allowed.length === answered.length && allowed.every((type) => answered.includes(type));
  return isSame
    ? []
    : [
        `reading one item has to answer application/json and the types of '${property}', which are ${sortedListOf(allowed)}, and it answers ${sortedListOf(answered)}`,
      ];
};

const sortedListOf = (texts: readonly string[]): string => `[${[...texts].sort().join(", ")}]`;

const wordProblemOf = (entry: Entry, word: FileWord, property: string): string | undefined => {
  const schema = entry.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (property === "id") {
    return "'id' names the file itself";
  }
  return typeProblemOf(word, schema) ?? writingProblemOf(entry, word, property, schema);
};

const typeProblemOf = (word: FileWord, schema: Json): string | undefined => {
  if (word === FileWord.size) {
    return typeOf(schema) === SchemaType.integer
      ? undefined
      : "it holds a count of bytes, so it has to be an integer";
  }
  if (typeOf(schema) !== SchemaType.string) {
    return "the property is no text";
  }
  if (word === FileWord.at && textAt(schema, "format") !== "date-time") {
    return "it holds a time, so its format has to be date-time";
  }
  return word === FileWord.content && !isBase64(schema)
    ? "it holds bytes, so it needs the format byte or the contentEncoding base64"
    : undefined;
};

const isBase64 = (schema: Json): boolean =>
  textAt(schema, "format") === "byte" || textAt(schema, "contentEncoding") === "base64";

/** Who writes a property, and who reads it. */
const writingProblemOf = (
  { schema: item }: Entry,
  word: FileWord,
  property: string,
  schema: Json,
): string | undefined => {
  const isReadOnly = isTrueAt(schema, "readOnly");
  if (MADE_WORDS.includes(word)) {
    return isReadOnly ? undefined : "the application gives its value, so it has to be read-only";
  }
  if (isReadOnly) {
    return "whoever adds a file gives its value, so it must not be read-only";
  }
  if (word === FileWord.content && !isTrueAt(schema, "writeOnly")) {
    return "no item shows the content, so it has to be write-only";
  }
  const isRequired = elementTextsOf(memberOf(item, "required")).includes(property);
  return GIVEN_WORDS.includes(word) && !isRequired ? "the contract has to require it" : undefined;
};

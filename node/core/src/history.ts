import { type Json, listOfTexts, memberOf, textAt } from "./json.ts";
import type { Resource } from "./resource.ts";

/** What an entry can say of a change, each in a property of its own. */
export const HistoryWord = {
  item: "item",
  at: "at",
  what: "what",
  by: "by",
  name: "name",
  changed: "changed",
} as const;
export type HistoryWord = (typeof HistoryWord)[keyof typeof HistoryWord];

/** The items of a resource that nobody writes: each tells of one change of an item of another resource. */
export interface History {
  readonly of: string;
  /** The property that holds what the word says, for each word that the weave file uses. */
  readonly properties: ReadonlyMap<HistoryWord, string>;
  /** The properties of the other item that an entry shows as they were after the change, or at last before a deletion. */
  readonly values: readonly string[];
}

export const historyIn = (value: Json | undefined): { readonly history?: History } => {
  if (value === undefined) {
    return {};
  }
  const words = Object.values(HistoryWord).filter((word) => memberOf(value, word) !== undefined);
  return {
    history: {
      of: textAt(value, "of"),
      properties: new Map(words.map((word) => [word, textAt(value, word)])),
      values: listOfTexts(memberOf(value, "values")),
    },
  };
};

/**
 * What is wrong with the histories of a file, once all its resources are read: a history must not tell people what
 * the items themselves keep from them.
 */
export const historyProblemsOf = (resources: ReadonlyMap<string, Resource>): readonly string[] =>
  [...resources.values()].flatMap((resource) => {
    const { path, history } = resource;
    const source = history === undefined ? undefined : resources.get(history.of);
    return history === undefined || source === undefined
      ? []
      : closedProblemsOf(resource, history, source).map((problem) => `${path}: history: ${problem}`);
  });

const closedProblemsOf = (
  { own, seen }: Resource,
  { of, values }: History,
  source: Resource,
): readonly string[] => [
  ...(source.history === undefined ? [] : [`${of} is a history itself`]),
  ...(source.own === undefined || source.own.all.isEverybody || own !== undefined
    ? []
    : [`not everybody sees the items of ${of}, so the history needs an 'own' too`]),
  ...values
    .filter((property) => source.seen.has(property) && !seen.has(property))
    .map(
      (property) =>
        `not everybody sees '${property}' of ${of}, so the history has to say under 'seen' who does`,
    ),
];

/** The resources that tell of the changes of this one. */
export const historiesOf = (resources: ReadonlyMap<string, Resource>, path: string): readonly Resource[] =>
  [...resources.values()].filter(({ history }) => history?.of === path);

/** The paths of the resources that a history has to do with: each history, and what it tells of. */
export const historyPathsOf = (resources: ReadonlyMap<string, Resource>): ReadonlySet<string> =>
  new Set(
    [...resources.values()].flatMap(({ path, history }) => (history === undefined ? [] : [path, history.of])),
  );

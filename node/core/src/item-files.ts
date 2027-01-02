import type { ItemReference } from "./item-references.ts";
import { type Json, memberOf, textAt } from "./json.ts";
import type { Resource } from "./resource.ts";

/** What the application knows of a file and a caller may see, each in a property of its own. */
export const FileWord = {
  item: "item",
  content: "content",
  type: "type",
  name: "name",
  size: "size",
  at: "at",
} as const;
export type FileWord = (typeof FileWord)[keyof typeof FileWord];

/** The items of a resource are files, such as photos and receipts, each at an item of another resource. */
export interface ItemFiles {
  readonly of: string;
  /** The property that holds what the word says, for each word that the weave file uses. */
  readonly properties: ReadonlyMap<FileWord, string>;
  /** How many bytes one file may hold. */
  readonly maxBytes: number;
}

/** Ten mebibytes: a photo of a phone as it was taken, or a scan of several pages. */
export const DEFAULT_MAX_FILE_BYTES = 10_485_760;

export const itemFilesIn = (value: Json | undefined): { readonly files?: ItemFiles } => {
  if (value === undefined) {
    return {};
  }
  const words = Object.values(FileWord).filter((word) => memberOf(value, word) !== undefined);
  return {
    files: {
      of: textAt(value, "of"),
      properties: new Map(words.map((word) => [word, textAt(value, word)])),
      maxBytes: Number(memberOf(value, "maxBytes") ?? DEFAULT_MAX_FILE_BYTES),
    },
  };
};

/** The property of a word that every resource of files has, such as its content. */
export const filePropertyOf = ({ properties }: ItemFiles, word: FileWord): string =>
  properties.get(word) ?? "";

/** The properties that no column holds: what each read asks anew, and the content of a file, which lies beside its item. */
export const unstoredOf = ({
  totals,
  files,
}: {
  readonly totals: ReadonlyMap<string, unknown>;
  readonly files?: ItemFiles;
}): ReadonlySet<string> =>
  new Set([...totals.keys(), ...(files === undefined ? [] : [filePropertyOf(files, FileWord.content)])]);

/** The link of each file to its item. Unlike a reference it lets the item go, and its files with it. */
export const fileLinksOf = (resources: ReadonlyMap<string, Resource>): readonly ItemReference[] =>
  [...resources.values()].flatMap(({ path, files }) =>
    files === undefined ? [] : [{ from: path, property: filePropertyOf(files, FileWord.item), to: files.of }],
  );

/** What is wrong with the files of a weave file, once all its resources are read. */
export const fileProblemsOf = (resources: ReadonlyMap<string, Resource>): readonly string[] =>
  [...resources.values()].flatMap((resource) => {
    const { path, files } = resource;
    const source = files === undefined ? undefined : resources.get(files.of);
    return files === undefined || source === undefined
      ? []
      : sourceProblemsOf(resource, files, source).map((problem) => `${path}: files: ${problem}`);
  });

const sourceProblemsOf = ({ own }: Resource, { of }: ItemFiles, source: Resource): readonly string[] => [
  ...(source.files === undefined ? [] : [`the items of ${of} are files themselves`]),
  ...(source.history === undefined ? [] : [`${of} is a history, and nobody adds a file to an entry`]),
  ...(source.own === undefined || source.own.all.isEverybody || own !== undefined
    ? []
    : [`not everybody sees the items of ${of}, so the files need an 'own' too`]),
];

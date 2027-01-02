import {
  FileWord,
  filePropertyOf,
  type ItemFiles,
  type JsonObject,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import { withExactMember, withoutMember } from "./exact-member.ts";
import { Problem } from "./problem.ts";
import { HttpStatus } from "./status.ts";
import type { ContentOf, Store } from "./store.ts";

/** Where the contents of files lie, each beside its item and written in the transaction of the item. */
export interface Contents {
  keep(id: string, content: Uint8Array): Promise<void>;
  readonly of: ContentOf;
  forget(id: string): Promise<void>;
}

/**
 * The store of a resource of files: it takes the content out of a new item and keeps it beside the item, so that no list
 * ever reads it. Each other resource keeps its store.
 */
export const fileStoreOf = (resource: Resource, store: Store, contents: Contents): Store => {
  const { files } = resource;
  return files === undefined
    ? store
    : {
        ...store,
        create: async (item, person, asked) => {
          const content = contentIn(files, item);
          const created = await store.create(keptOf(files, item, content.length), person, asked);
          await contents.keep(textAt(created, "id"), content);
          return created;
        },
        delete: async (id, expected, person) => {
          await store.delete(id, expected, person);
          await contents.forget(id);
        },
        contentOf: contents.of,
      };
};

const BASE64 = "base64";

/** The bytes that the item brings along. Only the one way in which base64 writes them counts. */
const contentIn = (files: ItemFiles, item: JsonObject): Uint8Array => {
  const property = filePropertyOf(files, FileWord.content);
  const written = textAt(item, property);
  const content = Buffer.from(written, BASE64);
  if (content.toString(BASE64) !== written) {
    const message = "is not base64";
    throw new Problem(HttpStatus.unprocessableContent, `'${property}' ${message}`, [{ property, message }]);
  }
  if (content.length > files.maxBytes) {
    throw new Problem(HttpStatus.contentTooLarge, `A file may hold ${files.maxBytes} bytes at most`);
  }
  return content;
};

/** What the table holds of a new file: all but its content, and what only the application knows of it. */
const keptOf = (files: ItemFiles, item: JsonObject, size: number): JsonObject => {
  const made = { [FileWord.size]: size, [FileWord.at]: new Date().toISOString() };
  const given = withoutMember(item, filePropertyOf(files, FileWord.content));
  return Object.entries(made).reduce((kept, [word, value]) => {
    const property = files.properties.get(word as FileWord);
    return property === undefined ? kept : withExactMember(kept, property, value);
  }, given);
};

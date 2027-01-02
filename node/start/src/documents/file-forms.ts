import {
  FileWord,
  filePropertyOf,
  type JsonObject,
  memberOf,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import {
  type DocumentForm,
  notFoundProblemOf,
  type Store,
  type WrittenDocument,
} from "@de-braighter/hexagon-flow";
import { fileDispositionOf } from "./file-name.ts";

/**
 * Somebody has uploaded the file, and it comes from the address of the application. So a browser that opens it lets it
 * run nothing, load nothing and stand in no frame.
 */
const POLICY =
  "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; sandbox";

/** The form of a file that its contents have: each file in the type that it came with. None for other resources. */
export const fileFormsOf = (resource: Resource, { contentOf }: Store): readonly DocumentForm[] => {
  const { files } = resource;
  if (files === undefined || contentOf === undefined) {
    return [];
  }
  const typeOf = (item: JsonObject) => memberOf(item, filePropertyOf(files, FileWord.type));
  const nameProperty = files.properties.get(FileWord.name);
  const writtenOf = async (item: JsonObject): Promise<WrittenDocument> => {
    const id = textAt(item, "id");
    const content = await contentOf(id);
    if (content === undefined) {
      throw notFoundProblemOf(id);
    }
    const name = nameProperty === undefined ? "" : textAt(item, nameProperty);
    return {
      contentType: String(typeOf(item)),
      headers: { "Content-Security-Policy": POLICY, "Content-Disposition": fileDispositionOf(name) },
      content,
    };
  };
  return resource.documentTypes.map((mediaType) => ({
    mediaType,
    isOf: (item) => typeOf(item) === mediaType,
    writtenOf,
  }));
};

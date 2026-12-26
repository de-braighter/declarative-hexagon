import { type ApplicationFile, FileKind } from "@de-braighter/hexagon-core";

/** The name of a file, as the schema of ui.yaml allows it: folders and a name of plain signs, and an ending. */
export const BESIDE_NAME = /^[A-Za-z0-9_-]+(\/[A-Za-z0-9_-]+)*\.[a-z]+$/;

/** What keeps a page from a file. */
export interface Unread {
  readonly problem: string;
}

/**
 * The bytes of a file that ui.yaml names beside itself: a text, a style, a logo or a part. It lies below the folder
 * of ui.yaml, never above it and never behind a link, and it is no larger than its kind allows.
 */
export const besideFileOf = (
  { files, path }: ApplicationFile,
  name: string,
  maxBytes: number,
): Uint8Array | Unread => {
  const { dirname, resolve } = files.paths;
  let file = resolve(dirname(path));
  for (const segment of name.split("/")) {
    file = resolve(file, segment);
    if (files.isLink(file)) {
      return { problem: "is a link, and ui.yaml names files only" };
    }
  }
  if (files.kindOf(file) !== FileKind.file) {
    return { problem: "is no file" };
  }
  try {
    const bytes = files.bytesOf(file);
    return bytes.length > maxBytes ? { problem: `is larger than ${maxBytes} bytes` } : bytes;
  } catch {
    return { problem: "cannot be read" };
  }
};

export const isUnread = (read: Uint8Array | Unread): read is Unread => !(read instanceof Uint8Array);

import { lstatSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";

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
export const besideFileOf = (ui: string, name: string, maxBytes: number): Uint8Array | Unread => {
  let file = resolve(dirname(ui));
  for (const segment of name.split("/")) {
    file = join(file, segment);
    if (lstatSync(file, { throwIfNoEntry: false })?.isSymbolicLink() === true) {
      return { problem: "is a link, and ui.yaml names files only" };
    }
  }
  if (lstatSync(file, { throwIfNoEntry: false })?.isFile() !== true) {
    return { problem: "is no file" };
  }
  try {
    if (lstatSync(file).size > maxBytes) {
      return { problem: `is larger than ${maxBytes} bytes` };
    }
    return readFileSync(file);
  } catch {
    return { problem: "cannot be read" };
  }
};

export const isUnread = (read: Uint8Array | Unread): read is Unread => !(read instanceof Uint8Array);

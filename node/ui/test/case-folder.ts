import { mkdirSync, mkdtempSync, symlinkSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";

/** One entry of the folder of a case: a text, bytes in hex, a link as written, or an empty folder. */
export interface FolderEntry {
  readonly name: string;
  readonly text?: string;
  readonly hex?: string;
  readonly link?: string;
  readonly folder?: boolean;
}

/** One shared case of another page: the entries of its folder. */
export interface FolderCase {
  readonly name: string;
  /** The folder as the start is given it, from the folder around it; `page` without it. */
  readonly given?: string;
  readonly files: readonly FolderEntry[];
}

/** A folder that holds a folder `page` with the entries of the case, a file `outside.txt` and a folder `elsewhere`, as Java builds it. */
export const aroundOf = (entries: readonly FolderEntry[]): string => {
  const around = mkdtempSync(join(tmpdir(), "ui-folder"));
  writeFileSync(join(around, "outside.txt"), "outside");
  mkdirSync(join(around, "elsewhere"));
  const folder = join(around, "page");
  mkdirSync(folder);
  for (const entry of entries) {
    writeEntry(join(folder, entry.name), entry);
  }
  return around;
};

const writeEntry = (path: string, entry: FolderEntry): void => {
  mkdirSync(dirname(path), { recursive: true });
  if (entry.folder === true) {
    mkdirSync(path, { recursive: true });
  } else if (entry.link !== undefined) {
    symlinkSync(entry.link, path);
  } else {
    writeFileSync(path, entry.hex === undefined ? (entry.text ?? "") : Buffer.from(entry.hex, "hex"));
  }
};

import { randomUUID } from "node:crypto";
import {
  closeSync,
  fsyncSync,
  linkSync,
  mkdirSync,
  openSync,
  readdirSync,
  readFileSync,
  rmSync,
  statSync,
  writeSync,
} from "node:fs";
import { join, resolve } from "node:path";

/** The character set of every archive file, as Java writes it. */
const UTF8 = "utf8";
/** Java refuses a file that is no UTF-8 (ARCHIVE.md A4), so the reader must not replace such bytes. */
const STRICT_UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

/** The files of an archive by folder and name: the port through which the archive reads and writes. */
export interface ArchiveFiles {
  /** The text of a file, or null when there is none. */
  read(folder: string, name: string): string | null;
  /** Writes a file that does not exist yet; answers false, and writes nothing, when it exists already. */
  create(folder: string, name: string, text: string): boolean;
  /** The names of the regular files of a folder, none when it is missing. */
  names(folder: string): readonly string[];
}

const NOT_FOUND = "ENOENT";
const EXISTS = "EEXIST";
const TEMPORARY_PREFIX = "decision-";
const TEMPORARY_SUFFIX = ".tmp";

const codeOf = (failure: unknown): unknown =>
  failure instanceof Error && "code" in failure ? failure.code : undefined;

/** A name no other writer picks, in this process or another, as Java's Files.createTempFile gives one. */
function temporaryNameOf(name: string): string {
  return `${TEMPORARY_PREFIX}${name}-${randomUUID()}${TEMPORARY_SUFFIX}`;
}

/** Links the written file into place; answers false when the target exists, as only the link can tell. */
function linkInPlace(temporary: string, target: string): boolean {
  try {
    linkSync(temporary, target);
    return true;
  } catch (failure) {
    if (codeOf(failure) === EXISTS) {
      return false;
    }
    throw failure;
  }
}

/** Whether a name of a folder is a regular file, following a symbolic link as Java's Files.isRegularFile does. */
function isRegularFile(path: string): boolean {
  try {
    return statSync(path).isFile();
  } catch {
    return false;
  }
}

function writeDurably(path: string, text: string) {
  const descriptor = openSync(path, "wx");
  try {
    writeSync(descriptor, text, null, UTF8);
    fsyncSync(descriptor);
  } finally {
    closeSync(descriptor);
  }
}

/** The archive's files in a directory, each written to a temporary file, forced to disk and linked into place. */
export function directoryFiles(folderOfArchive: string): ArchiveFiles {
  // As Java resolves the folder once, a later change of the current folder does not move the archive.
  const directory = resolve(folderOfArchive);
  return {
    read(folder, name) {
      try {
        return STRICT_UTF8.decode(readFileSync(join(directory, folder, name)));
      } catch (failure) {
        if (codeOf(failure) === NOT_FOUND) {
          return null;
        }
        throw failure;
      }
    },
    create(folder, name, text) {
      const base = join(directory, folder);
      mkdirSync(base, { recursive: true });
      const temporary = join(base, temporaryNameOf(name));
      try {
        writeDurably(temporary, text);
        return linkInPlace(temporary, join(base, name));
      } finally {
        rmSync(temporary, { force: true });
      }
    },
    names(folder) {
      try {
        const base = join(directory, folder);
        return readdirSync(base).filter((name) => isRegularFile(join(base, name)));
      } catch (failure) {
        if (codeOf(failure) === NOT_FOUND) {
          return [];
        }
        throw failure;
      }
    },
  };
}

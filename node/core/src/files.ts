import type { Paths } from "./paths.ts";

/** What may lie at a path. */
export const FileKind = { file: "file", folder: "folder" } as const;
export type FileKind = (typeof FileKind)[keyof typeof FileKind];

/**
 * The driven port behind which the files of an application lie: its weave file, its contracts, and what they name
 * beside them. They may lie in a folder of the disk, in the memory of a browser, or in a row of a database. They are
 * read while an application is put together, and never for a request.
 */
export interface ApplicationFiles {
  /** How a path of these files is written. */
  readonly paths: Paths;
  /** What lies at the path, also behind a link, or nothing where nothing lies there. */
  kindOf(path: string): FileKind | undefined;
  /** Whether the path itself is a link. Files without links answer no. */
  isLink(path: string): boolean;
  /** The bytes of the file. Throws where it cannot be read. */
  bytesOf(path: string): Uint8Array;
  /** The names of what lies in the folder, without what lies below them. */
  namesIn(folder: string): readonly string[];
}

/** One file, and the files that it lies among. */
export interface ApplicationFile {
  readonly files: ApplicationFiles;
  readonly path: string;
}

/** Whether a file stands at the path; a folder or nothing answers no. */
export const isFile = ({ files, path }: ApplicationFile): boolean => files.kindOf(path) === FileKind.file;

/** The file at a path that this one names, seen from its own folder. */
export const fileBesideOf = ({ files, path }: ApplicationFile, name: string): ApplicationFile => ({
  files,
  path: files.paths.resolve(files.paths.dirname(path), name),
});

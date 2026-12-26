import { lstatSync, readdirSync, readFileSync, statSync } from "node:fs";
import * as nodePaths from "node:path";
import { type ApplicationFile, type ApplicationFiles, FileKind } from "@de-braighter/hexagon-core";

/** The files of an application on the disk of this machine. A relative path starts at the working folder. */
export const diskFiles: ApplicationFiles = {
  paths: nodePaths,
  kindOf: (path) => {
    const found = statSync(path, { throwIfNoEntry: false });
    if (found?.isFile() === true) {
      return FileKind.file;
    }
    return found?.isDirectory() === true ? FileKind.folder : undefined;
  },
  isLink: (path) => lstatSync(path, { throwIfNoEntry: false })?.isSymbolicLink() === true,
  bytesOf: (path) => readFileSync(path),
  namesIn: (folder) => readdirSync(folder),
};

/** A file on the disk of this machine. */
export const diskFileOf = (path: string): ApplicationFile => ({ files: diskFiles, path });

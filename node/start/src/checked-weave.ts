import type { ApplicationFiles } from "@de-braighter/hexagon-core";
import { diskFiles } from "@de-braighter/hexagon-files";
import { codeOf } from "./code.ts";
import { checkWeaveFile } from "./weave.ts";

/** Which files to check. */
export interface CheckOptions {
  /** The weave file of the application. */
  readonly weave: string;
  /** The files that the weave file lies among; those of the disk where none are given. */
  readonly files?: ApplicationFiles;
  /** The modules of the handwritten code: a file for the outermost weave file, or part=file. */
  readonly code?: readonly string[];
}

/**
 * Throws what is wrong with a weave file, its contracts, its rules and its pages, and what this build cannot serve.
 * Opens no port and no database. It says nothing of a sign-in, which belongs to the place where the application runs.
 */
export const checkWeave = async (options: CheckOptions): Promise<void> => {
  checkWeaveFile(
    { files: options.files ?? diskFiles, path: options.weave },
    await codeOf(options.code ?? []),
  );
};

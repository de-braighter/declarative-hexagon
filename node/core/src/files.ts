import { statSync } from "node:fs";

/** Whether a file stands at the path; a folder or nothing answers no. */
export const isFile = (path: string): boolean => statSync(path, { throwIfNoEntry: false })?.isFile() ?? false;

import type { ApplicationFile, ReadApplication } from "@de-braighter/hexagon-core";

/** The file that says what has happened to the data of an application, where its weave file names one. */
export const migrationsFileOf = ({ files, declarations }: ReadApplication): ApplicationFile | undefined =>
  declarations.migrations === undefined ? undefined : { files, path: declarations.migrations };

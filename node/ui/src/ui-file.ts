import type { ApplicationFile, Declarations } from "@de-braighter/hexagon-core";

/** The file that says how the pages differ from the contract, where the weave file names one. */
export const uiFileOf = ({ files, ui }: Declarations): ApplicationFile | undefined =>
  ui === undefined ? undefined : { files, path: ui };

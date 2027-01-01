import type { Entry } from "./contract-entry.ts";
import { DefaultPart } from "./resource.ts";
import { partsOf } from "./resource-of.ts";
import { storedEntryOf } from "./totals.ts";
import type { WeaveFile } from "./weave-file.ts";

/** What the contract says of the resources whose items lie in tables, or in memory in their place, as they are stored. Groups are not. */
export const keptEntriesOf = (
  file: WeaveFile,
  contract: ReadonlyMap<string, Entry>,
): ReadonlyMap<string, Entry> => {
  const kept = new Map<string, Entry>();
  for (const [path, entry] of contract) {
    const special = file.resources.get(path);
    if (
      special !== undefined &&
      special.groups === undefined &&
      partsOf(special, file.delegates).driven === DefaultPart.driven
    ) {
      kept.set(path, storedEntryOf(entry, special.totals));
    }
  }
  return kept;
};

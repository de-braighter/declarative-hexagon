import { type Json, valueAt } from "@de-braighter/hexagon-core";
import { placeAt, textOfPlace } from "./node-text.ts";

/** The start of a reference inside the same file. */
const OWN_FILE = "#/";

/** The schema that a reference leads to, or the schema itself, as Java's Nested.resolved follows it. */
export const resolvedOf = (schema: Json | undefined, root: Json): Json | undefined => {
  const seen = new Set<string>();
  let found = schema;
  for (let reference = referenceOf(found); isOpen(reference, seen); reference = referenceOf(found)) {
    seen.add(reference);
    found = valueAt(root, reference.slice(1));
  }
  return found;
};

const referenceOf = (schema: Json | undefined): string => textOfPlace(placeAt(schema, "$ref"));

const isOpen = (reference: string, seen: ReadonlySet<string>): boolean =>
  reference.startsWith(OWN_FILE) && !seen.has(reference);

import { createHash } from "node:crypto";
import {
  isList,
  isObject,
  type Json,
  membersOf,
  REVISION_COLUMN,
  type Resource,
  SchemaType,
  tracksRevision,
  typeOf,
} from "@de-braighter/hexagon-core";
import { numberTextAt } from "@de-braighter/hexagon-flow";

/** The columns of each table that the contract asks for, with the type of each, in the order of the resources. */
export const wantedOf = (
  resources: readonly Resource[],
): ReadonlyMap<string, ReadonlyMap<string, string>> => {
  const wanted = new Map<string, Map<string, string>>();
  for (const resource of resources) {
    const columns = wanted.get(resource.table) ?? new Map<string, string>();
    for (const [property, schema] of resource.properties) {
      columns.set(resource.columns.get(property) ?? property, typeOf(schema));
    }
    wanted.set(resource.table, columns);
  }
  return wanted;
};

/** What the contract asks of one table, with the column of the revision, sorted by name as Java's TreeMap holds it. */
export const tableColumnsOf = (
  resources: readonly Resource[],
  table: string,
): ReadonlyMap<string, string> => {
  const columns = new Map(wantedOf(resources).get(table) ?? []);
  if (resources.some((resource) => resource.table === table && tracksRevision(resource))) {
    columns.set(REVISION_COLUMN, SchemaType.string);
  }
  return new Map([...columns].sort(([one], [other]) => (one < other ? -1 : Number(one > other))));
};

/**
 * What the rows of a table are checked against, as the Java build fingerprints it: the columns and the item schema of
 * each resource of the table, as Java's Map.toString and Jackson's JsonNode.toString write them, in SHA-256.
 */
export const checkOf = (resources: readonly Resource[], table: string): string =>
  sha256Of(
    resources
      .filter((resource) => resource.table === table)
      .map((resource) => `${mapTextOf(resource.columns)} ${nodeTextOf(resource.schema, undefined, "")}`)
      .join("\n"),
  );

export const sha256Of = (text: string): string => createHash("sha256").update(text, "utf8").digest("hex");

/** As Java's AbstractMap.toString: {key=value, key=value}. */
const mapTextOf = (map: ReadonlyMap<string, string>): string =>
  `{${[...map].map(([key, value]) => `${key}=${value}`).join(", ")}}`;

/** As Jackson's JsonNode.toString: compact, a decimal as BigDecimal.toString writes it, a text escaped as Jackson's writer does. */
export const nodeTextOf = (value: Json, holder: object | undefined, key: string): string => {
  if (typeof value === "number") {
    return holder === undefined ? String(value) : numberTextAt(holder, key, value);
  }
  if (isList(value)) {
    return `[${value.map((element, position) => nodeTextOf(element, value, String(position))).join(",")}]`;
  }
  if (isObject(value)) {
    return `{${membersOf(value)
      .map(([name, member]) => `${writerStringOf(name)}:${nodeTextOf(member, value, name)}`)
      .join(",")}}`;
  }
  return typeof value === "string" ? writerStringOf(value) : String(value);
};

const SHORT_ESCAPES: ReadonlyMap<string, string> = new Map([
  ['"', '\\"'],
  ["\\", "\\\\"],
  ["\b", "\\b"],
  ["\f", "\\f"],
  ["\n", "\\n"],
  ["\r", "\\r"],
  ["\t", "\\t"],
]);
const FIRST_PLAIN = 0x20;
const HEX = 16;
const ESCAPE_DIGITS = 4;

/** A text as Jackson's writer of characters writes it: a surrogate stays as it is, unlike in its writer of UTF-8. */
export const writerStringOf = (text: string): string => `"${[...text].map(escapedOf).join("")}"`;

const escapedOf = (character: string): string => {
  const code = character.charCodeAt(0);
  return (
    SHORT_ESCAPES.get(character) ??
    (code < FIRST_PLAIN ? `\\u${code.toString(HEX).toUpperCase().padStart(ESCAPE_DIGITS, "0")}` : character)
  );
};

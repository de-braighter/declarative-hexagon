import type { Entry } from "./contract-entry.ts";
import { unstoredOf } from "./item-files.ts";
import { elementTextsOf, isTrueAt, type Json, memberOf, membersOf } from "./json.ts";
import { type Action, DefaultPart, type Resource, type Total } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import type { Rules } from "./rules-port.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { Special } from "./special.ts";
import { withMember } from "./written.ts";

type Named = Pick<Entry, "schema" | "properties">;

/** What the table of a resource holds of an item: its schema and properties without these. */
const without = <Kept extends Named>(kept: Kept, unstored: ReadonlySet<string>): Kept => {
  if (unstored.size === 0) {
    return kept;
  }
  const { schema } = kept;
  const properties = membersOf(memberOf(schema, "properties")).filter(([name]) => !unstored.has(name));
  const required = memberOf(schema, "required");
  const stored = withMember(schema, "properties", Object.fromEntries(properties));
  return {
    ...kept,
    schema:
      required === undefined
        ? stored
        : withMember(
            stored,
            "required",
            elementTextsOf(required).filter((name) => !unstored.has(name)),
          ),
    properties: new Map([...kept.properties].filter(([name]) => !unstored.has(name))),
  };
};

export const storedEntryOf = (entry: Entry, special: Special): Entry => without(entry, unstoredOf(special));

/** The resource as its store keeps it: without the totals, and without the content of a file. */
export const storedResourceOf = (resource: Resource): Resource => without(resource, unstoredOf(resource));

/**
 * The totals of a resource, with every problem of how they fit the contract.
 * @param stored the entry without the totals, since a total reads what is stored
 */
export const totalsOf = (
  reading: ResourceReading,
  stored: Entry,
  rules: Rules,
  actions: ReadonlyMap<string, Action>,
): ReadonlyMap<string, Total> => {
  const { path, special, keptEntries } = reading;
  const totals = new Map<string, Total>();
  for (const [property, specification] of special.totals) {
    const problem = problemOf(reading, property);
    const type = typeOf(reading.entry.properties.get(property) ?? null);
    const others = { path, references: special.references, entries: keptEntries };
    const found =
      problem === undefined ? rules.total(stored, specification, type, actions, others) : { problem };
    if ("problem" in found) {
      reading.problems.push(`${path}: total '${property}': ${found.problem}`);
    } else {
      totals.set(property, found.total);
    }
  }
  return totals;
};

const problemOf = ({ entry, special, parts }: ResourceReading, property: string): string | undefined => {
  const schema: Json | undefined = entry.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (!isTrueAt(schema, "readOnly")) {
    return "the property has to be read-only, since nobody writes a total";
  }
  if (!isNumber(typeOf(schema))) {
    return "the property is no number";
  }
  if (parts.driven !== DefaultPart.driven) {
    return `it needs the driven adapter '${DefaultPart.driven}'`;
  }
  if (special.columns.has(property)) {
    return "a total is not stored, so it has no column";
  }
  const setting = [...special.actions].find(([, { set }]) => set.has(property));
  return setting === undefined ? undefined : `the action '${setting[0]}' sets it, but nobody writes a total`;
};

const isNumber = (type: string): boolean => type === SchemaType.integer || type === SchemaType.number;

/** The paths of the resources that a total or a group has to do with: those that have one, and those that it asks. */
export const totalledPathsOf = (resources: ReadonlyMap<string, Resource>): ReadonlySet<string> =>
  new Set(
    [...resources.values()].flatMap(({ path, totals, groups }) => [
      ...[...totals.values()].flatMap(({ asks }) => [path, asks]),
      ...(groups === undefined ? [] : [path, groups.of]),
    ]),
  );

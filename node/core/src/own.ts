import { type Admitted, admittedTextOf } from "./admitted.ts";
import { listText } from "./contract-document.ts";
import type { Entry } from "./contract-entry.ts";
import { isTrueAt } from "./json.ts";
import { DefaultPart, type Own, type RuleBinding } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { OwnSpecification } from "./special.ts";

/** What the check of the owners reads. */
interface OwnReading extends ResourceReading {
  /** The entry without the totals. */
  readonly stored: Entry;
  readonly ruleBindings: ReadonlyMap<string, RuleBinding>;
}

/** Whose an item is, with a problem if that does not fit the contract. */
export const ownOf = (reading: OwnReading): { readonly own?: Own } => {
  const { path, special, problems } = reading;
  const { own } = special;
  if (own === undefined) {
    return {};
  }
  const problem =
    partsProblemOf(reading) ??
    callersProblemOf(reading) ??
    propertyProblemOf(reading, own.by) ??
    nameProblemOf(reading, own);
  if (problem !== undefined) {
    problems.push(`${path}: own: ${problem}`);
    return {};
  }
  return { own: { ...own, description: descriptionOf(own) } };
};

const partsProblemOf = ({ parts }: OwnReading): string | undefined =>
  parts.driven === DefaultPart.driven && parts.usecase === DefaultPart.usecase
    ? undefined
    : `it needs the use case '${DefaultPart.usecase}' and the driven adapter '${DefaultPart.driven}'`;

/** Who is not signed in would otherwise see the items of everybody. */
const callersProblemOf = ({ http, entry }: OwnReading): string | undefined => {
  if (!http) {
    return "only messages reach the items, and they belong to nobody";
  }
  const openOperations = [...entry.operations.values()]
    .map(({ name }) => name)
    .filter((name) => entry.accesses.get(name)?.isOpen !== false);
  const openTogether = [...entry.togethers.values()]
    .filter(({ access }) => access.isOpen)
    .map(({ operation }) => operation.name);
  const open = [...new Set([...openOperations, ...openTogether])].sort();
  return open.length === 0 ? undefined : `everybody may call ${listText(open)}, also without a sign-in`;
};

const propertyProblemOf = (
  { stored, special, ruleBindings }: OwnReading,
  property: string,
): string | undefined => {
  const schema = stored.properties.get(property);
  if (property === "id") {
    return "'id' names the item itself";
  }
  if (schema === undefined || typeOf(schema) !== SchemaType.string) {
    return `'${property}' is no text of the item`;
  }
  if (special.state === property) {
    return `'${property}' is the state of the item`;
  }
  if (special.numbers.has(property)) {
    return `'${property}' is a consecutive number`;
  }
  const giving = [...ruleBindings.values()].find(({ outputs }) => outputs.has(property));
  return giving === undefined
    ? undefined
    : `'${property}' already gets its value from the rule '${giving.name}'`;
};

/** A caller who names somebody else names an id, and nobody knows the name of it. */
const nameProblemOf = (reading: OwnReading, { by, name }: OwnSpecification): string | undefined => {
  if (name === undefined) {
    return undefined;
  }
  if (name === by) {
    return `'${name}' cannot hold both the id and the name`;
  }
  const writable = [by, name].find((one) => !isTrueAt(reading.stored.properties.get(one), "readOnly"));
  return (
    propertyProblemOf(reading, name) ??
    (writable === undefined ? undefined : `with a name, '${writable}' has to be read-only`)
  );
};

const admittedText = (all: Admitted): string =>
  all.isEverybody || all.roles.length > 0 ? `, all for ${admittedTextOf(all)}` : "";

/** As the model writes it, such as `by workerId named worker, all for [LEAD]`. */
const descriptionOf = ({ by, name, all }: OwnSpecification): string =>
  `by ${by}${name === undefined ? "" : ` named ${name}`}${admittedText(all)}`;

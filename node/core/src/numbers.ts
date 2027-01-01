import { listText } from "./contract-document.ts";
import type { Entry } from "./contract-entry.ts";
import { elementTextsOf, isTrueAt, type JsonObject, memberOf, textAt } from "./json.ts";
import { type ConsecutiveNumber, DefaultPart, type Resource, type RuleBinding } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { NumberSpecification } from "./special.ts";

/** The places of a form: the number itself, with the least count of its digits, and the year of a date of the item. */
const NUMBER_PLACE = /\{number(?::([1-9]))?\}/;
const YEAR_PLACE = "{year}";

/** A number with more digits is none of ours, so that both builds count without losing any. */
const DIGITS = /^\d{1,15}$/;

/** A date of the contract, whose year a form may show. */
const DATE = /^(\d{4})-\d{2}-\d{2}$/;

/** What a check of one number reads. */
interface NumberReading extends ResourceReading {
  /** The entry without the totals. */
  readonly stored: Entry;
  readonly ruleBindings: ReadonlyMap<string, RuleBinding>;
}

/** The consecutive numbers of a resource, with every problem of how they fit the contract. */
export const numbersOf = (reading: NumberReading): ReadonlyMap<string, ConsecutiveNumber> => {
  const { path, special, problems } = reading;
  const numbers = new Map<string, ConsecutiveNumber>();
  for (const [property, specification] of special.numbers) {
    const problem =
      propertyProblemOf(reading, property, specification) ??
      yearProblemOf(reading, specification) ??
      statesProblemOf(reading, property, specification) ??
      writerProblemOf(reading, property);
    if (problem === undefined) {
      numbers.set(property, { ...specification, description: descriptionOf(specification) });
    } else {
      problems.push(`${path}: number '${property}': ${problem}`);
    }
  }
  return numbers;
};

const propertyProblemOf = (
  { entry, parts }: NumberReading,
  property: string,
  { form }: NumberSpecification,
): string | undefined => {
  const schema = entry.properties.get(property);
  if (schema === undefined) {
    return "the contract has no such property";
  }
  if (property === "id") {
    return "'id' names the item itself";
  }
  if (!isTrueAt(schema, "readOnly")) {
    return "the property has to be read-only, since the application gives the number";
  }
  if (form === undefined && typeOf(schema) !== SchemaType.integer) {
    return "without a form the property has to be an integer";
  }
  if (form !== undefined && typeOf(schema) !== SchemaType.string) {
    return "with a form the property has to be a text";
  }
  return parts.driven === DefaultPart.driven
    ? undefined
    : `it needs the driven adapter '${DefaultPart.driven}'`;
};

const yearProblemOf = (
  { stored }: NumberReading,
  { form, date }: NumberSpecification,
): string | undefined => {
  const showsYear = form?.includes(YEAR_PLACE) === true;
  if (date === undefined) {
    return showsYear ? `'${YEAR_PLACE}' needs 'date', the property whose year counts` : undefined;
  }
  if (!showsYear) {
    return `'date' has no effect without '${YEAR_PLACE}' in the form`;
  }
  const schema = stored.properties.get(date);
  const isDate = typeOf(schema ?? null) === SchemaType.string && textAt(schema, "format") === "date";
  return isDate ? undefined : `'${date}' is no date of the item`;
};

const statesProblemOf = (
  { entry, special }: NumberReading,
  property: string,
  { states }: NumberSpecification,
): string | undefined => {
  if (states.length === 0) {
    return undefined;
  }
  const schema = entry.properties.get(special.state ?? "");
  if (special.state === undefined || schema === undefined) {
    return "'in' needs 'state', the name of a property with an enum";
  }
  const known = elementTextsOf(memberOf(schema, "enum"));
  const unknown = states.find((state) => !known.includes(state));
  if (unknown !== undefined) {
    return `'in' names the state '${unknown}', the contract knows ${listText(known)}`;
  }
  const first = textAt(schema, "default");
  const isRequired = elementTextsOf(memberOf(entry.schema, "required")).includes(property);
  return isRequired && !states.includes(first)
    ? `the contract requires it, but an item in state '${first}' has none yet`
    : undefined;
};

/** Who else would write the number. */
const writerProblemOf = ({ special, ruleBindings }: NumberReading, property: string): string | undefined => {
  if (special.totals.has(property)) {
    return "it is a total too";
  }
  const setting = [...special.actions].find(([, { set }]) => set.has(property));
  if (setting !== undefined) {
    return `the action '${setting[0]}' sets it, but only the application gives the number`;
  }
  const giving = [...ruleBindings.values()].find(({ outputs }) => outputs.has(property));
  return giving === undefined
    ? undefined
    : `the rule '${giving.name}' gives it a value, but only the application gives the number`;
};

/** As the model writes it, such as `R-{year}-{number:4} by issued in [sent] from 1`. */
const descriptionOf = ({ form, date, states, start }: NumberSpecification): string =>
  [
    form ?? "{number}",
    ...(date === undefined ? [] : [`by ${date}`]),
    ...(states.length === 0 ? [] : [`in ${listText(states)}`]),
    `from ${start}`,
  ].join(" ");

/** Whether an item in this state has to have the number. */
export const isNumbered = ({ state }: Resource, { states }: ConsecutiveNumber, item: JsonObject): boolean =>
  states.length === 0 || (state !== undefined && states.includes(textAt(item, state)));

/** The year of the item that its number shows, or undefined where its date is missing. */
export const numberYearOf = (date: string, item: JsonObject): string | undefined =>
  DATE.exec(textAt(item, date))?.[1];

/** The number as the item shows it. The year is needed only where the form shows one. */
export const shownNumberOf = (form: string, count: number, year = ""): string =>
  form
    .replace(YEAR_PLACE, () => year)
    .replace(NUMBER_PLACE, (_place, digits: string | undefined) =>
      String(count).padStart(Number(digits ?? 1), "0"),
    );

/** The highest number that these values show, or 0 if none shows any. Values of another form do not count. */
export const highestNumberOf = (
  { form = "{number}" }: ConsecutiveNumber,
  values: readonly string[],
  year = "",
): number => {
  const [before = "", , after = ""] = form.replace(YEAR_PLACE, () => year).split(NUMBER_PLACE);
  const counts = values
    .filter(
      (value) =>
        value.length > before.length + after.length && value.startsWith(before) && value.endsWith(after),
    )
    .map((value) => value.slice(before.length, value.length - after.length))
    .filter((digits) => DIGITS.test(digits))
    .map(Number);
  return counts.reduce((highest, count) => Math.max(highest, count), 0);
};

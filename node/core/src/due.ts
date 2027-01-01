import type { Entry } from "./contract-entry.ts";
import { textAt } from "./json.ts";
import { DefaultPart } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import type { Due, Transition } from "./special.ts";

/** Refuses an action that is due by itself where no item could tell when, or where it would be due again and again. */
export const checkDue = (
  reading: ResourceReading,
  stored: Entry,
  action: string,
  transition: Transition,
): void => {
  const { due } = transition;
  if (due === undefined) {
    return;
  }
  const problem = dateProblemOf(reading, stored, due) ?? inputProblemOf(reading, action, transition);
  if (problem !== undefined) {
    reading.problems.push(`${reading.path}: action '${action}': due: ${problem}`);
  }
};

const dateProblemOf = ({ parts }: ResourceReading, stored: Entry, { date }: Due): string | undefined => {
  if (parts.driven !== DefaultPart.driven) {
    return `it needs the driven adapter '${DefaultPart.driven}'`;
  }
  const schema = stored.properties.get(date);
  const isDate = typeOf(schema ?? null) === SchemaType.string && textAt(schema, "format") === "date";
  return isDate ? undefined : `'${date}' is no date of the item`;
};

const inputProblemOf = (
  { entry, special }: ResourceReading,
  action: string,
  transition: Transition,
): string | undefined => {
  if (entry.inputs.get(action)?.isRequired === true) {
    return "the action needs an input, which nobody gives";
  }
  const reached = reachedStatesOf(transition.to, [...special.actions.values()]);
  const again = transition.from.find((state) => reached.has(state));
  return again === undefined
    ? undefined
    : `the item would come back to '${again}' by itself, and the action would be due again and again`;
};

/** The states that an item gets to from this one without anybody calling an action, with the state itself. */
const reachedStatesOf = (first: string, transitions: readonly Transition[]): ReadonlySet<string> => {
  const reached = new Set([first]);
  // A set also visits what is added while it is walked through.
  for (const state of reached) {
    for (const { from, to, due } of transitions) {
      if (due !== undefined && from.includes(state)) {
        reached.add(to);
      }
    }
  }
  return reached;
};

/** As the model writes it, such as `30 days after issued`. */
export const dueTextOf = ({ date, days }: Due): string => {
  if (days === 0) {
    return `on ${date}`;
  }
  return `${Math.abs(days)} days ${days > 0 ? "after" : "before"} ${date}`;
};

const DAY_MILLISECONDS = 86_400_000;

/** The latest date with which an item is due on this day; both are written as the contract writes a date. */
export const latestDueDateOf = ({ days }: Due, today: string): string =>
  new Date(Date.parse(today) - days * DAY_MILLISECONDS).toISOString().slice(0, today.length);

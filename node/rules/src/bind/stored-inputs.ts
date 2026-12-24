import {
  type Action,
  type Entry,
  elementTextsOf,
  type Json,
  type Operation,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";
import { isBooleanAt, jsonAt, requires, textAt } from "./json-values.ts";
import { isNullable } from "./rule-fit.ts";

/** What fills the properties of an item: the rule of beforeCreate, and the actions between the states. */
export interface Filling {
  readonly entry: Entry;
  readonly state: string | undefined;
  readonly transitions: ReadonlyMap<string, Action>;
  readonly createOutputs: ReadonlySet<string>;
}

/** What a rule reads of the stored item must be there in every state in which it is asked. */
export function checkFilled(
  filling: Filling,
  binding: string,
  properties: readonly string[],
  actions: readonly Operation[],
): void {
  for (const property of [...new Set(properties)].sort().filter((name) => !isAlwaysFilled(filling, name))) {
    const states = statesFilling(filling, property);
    const isFilled =
      actions.length > 0 &&
      actions.every((action) => startsWithin(states, filling.transitions.get(segmentOf(action))));
    require(isFilled, `nothing fills 'stored.${property}' before rule binding '${binding}' reads it`);
  }
}

/** A client gives what is not read-only, and the application gives the id and the state. */
const isAlwaysFilled = ({ entry, state, createOutputs }: Filling, property: string): boolean =>
  !isBooleanAt(entry.properties.get(property), "readOnly") ||
  property === "id" ||
  property === state ||
  createOutputs.has(property);

/** What is wrong with an action that nobody has declared is said elsewhere. */
const startsWithin = (states: ReadonlySet<string>, transition: Action | undefined): boolean =>
  transition === undefined || transition.from.every((state) => states.has(state));

/** The states that an item reaches only with this property, because an action on the way there has set it. */
function statesFilling({ entry, state, transitions }: Filling, property: string): ReadonlySet<string> {
  const schema = state === undefined ? undefined : entry.properties.get(state);
  if (!isBooleanAt(schema, "readOnly")) {
    // Whoever may write the state reaches each one without an action.
    return new Set();
  }
  const states = new Set(elementTextsOf(jsonAt(schema, "enum")));
  states.delete(textAt(schema, "default"));
  let count: number;
  do {
    count = states.size;
    for (const transition of transitions.values()) {
      if (!keepsFilled(states, transition, property)) {
        states.delete(transition.to);
      }
    }
  } while (states.size < count);
  return states;
}

/** An action whose input is missing empties the property. */
const keepsFilled = (states: ReadonlySet<string>, transition: Action, property: string): boolean =>
  transition.set.has(property) ? alwaysSets(transition, property) : startsWithin(states, transition);

const alwaysSets = ({ set, input }: Action, property: string): boolean => {
  const name = set.get(property);
  return (
    name !== undefined &&
    input !== undefined &&
    isAlwaysGiven(input, name) &&
    !isNullable(input.properties.get(name), input.schema)
  );
};

/** Whether no call of an action leaves out this input. */
export const isAlwaysGiven = (
  input: { readonly schema: Json; readonly isRequired: boolean },
  name: string,
): boolean => input.isRequired && requires(input.schema, name);

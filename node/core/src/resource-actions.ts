import type { Entry } from "./contract-entry.ts";
import { checkDue } from "./due.ts";
import { checkInput } from "./input-checks.ts";
import type { Action } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";

/** The actions of the weave file with what the contract says of them. */
export const actionsOf = (reading: ResourceReading, stored: Entry): ReadonlyMap<string, Action> => {
  const actions = new Map<string, Action>();
  for (const [action, transition] of reading.special.actions) {
    const input = reading.entry.inputs.get(action);
    const together = reading.entry.togethers.get(action);
    actions.set(action, {
      ...transition,
      ...(input === undefined ? {} : { input }),
      ...(together === undefined ? {} : { together }),
    });
    checkInput(reading, action, transition, input?.properties ?? new Map());
    checkDue(reading, stored, action, transition);
  }
  return actions;
};

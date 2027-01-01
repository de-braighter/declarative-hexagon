import type { Action, Json, Resource } from "@de-braighter/hexagon-core";
import type { Drawing, ViewObject } from "./drawing.ts";
import { fieldsOf } from "./fields.ts";
import { reportUnknown } from "./named.ts";
import { memberAt, textOr } from "./node-text.ts";
import { wordsOf } from "./words.ts";

/** The actions of a resource, each with the states it starts from and the fields of its input, if it takes any. */
export const actionsOf = (
  drawing: Drawing,
  where: string,
  resource: Resource,
  own: Json | undefined,
): Json[] => {
  reportUnknown(drawing, `${where}: actions`, own, new Set(resource.actions.keys()), "action");
  const shownOf = ([name, action]: [string, Action]): Json =>
    actionShownOf(drawing, where, name, action, memberAt(own, name));
  return [...resource.actions].map(shownOf);
};

/** One action as the page shows it: its name, its label, the states it starts from and the fields of its input. */
const actionShownOf = (
  drawing: Drawing,
  where: string,
  name: string,
  action: Action,
  mine: Json | undefined,
): Json => {
  const shown: ViewObject = { name, label: textOr(mine, "label", wordsOf(name)), from: [...action.from] };
  const confirm = memberAt(mine, "confirm");
  if (typeof confirm === "string") {
    shown.confirm = confirm;
  }
  if (action.together !== undefined) {
    shown.together = action.together.most;
  }
  const place = `${where}: actions: ${name}`;
  if (action.input === undefined) {
    reportUnknown(drawing, `${place}: fields`, memberAt(mine, "fields"), new Set(), "input");
  } else {
    const { properties, schema } = action.input;
    shown.fields = fieldsOf(drawing, { where: place, properties, schema, own: memberAt(mine, "fields") });
  }
  return shown;
};

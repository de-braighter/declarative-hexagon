import { type Admitted, admittedOf } from "./admitted.ts";
import { type GroupSpecification, groupSpecificationOf } from "./groups.ts";
import { type History, historyIn } from "./history.ts";
import { type ItemFiles, itemFilesIn } from "./item-files.ts";
import {
  elementTextsOf,
  isList,
  type Json,
  listOfTexts,
  memberOf,
  membersOf,
  textAt,
  textOf,
} from "./json.ts";

/** The names of the three parts; any of them may be absent. */
export interface Delegates {
  readonly driving?: string;
  readonly usecase?: string;
  readonly driven?: string;
}

/** When an action is due without anybody calling it: on a date of the item, or days after it, or before it if there are less than none. */
export interface Due {
  readonly date: string;
  readonly days: number;
}

/** From which states an action is allowed, to which state it leads and which input it stores, by property. */
export interface Transition {
  readonly from: readonly string[];
  readonly to: string;
  readonly set: ReadonlyMap<string, string>;
  readonly due?: Due;
}

/** How a property gets the next number of a row. */
export interface NumberSpecification {
  /** The first number of a row, unless the items already show a higher one. */
  readonly start: number;
  /** The text around the number, such as `R-{year}-{number:4}`. Without one the property holds the number itself. */
  readonly form?: string;
  /** The property whose year the form shows. Each year has a row of its own. */
  readonly date?: string;
  /** The states in which an item has to have its number. Without any it gets one at once. */
  readonly states: readonly string[];
}

/** Whose an item is, and who sees those of everybody. */
export interface OwnSpecification {
  /** The property that holds the id of the person. */
  readonly by: string;
  /** The property that holds the name of the person, for others to read. */
  readonly name?: string;
  /** Who sees and changes the items of everybody. */
  readonly all: Admitted;
}

/** What is different about one resource. Everything is optional. */
export interface Special extends Delegates {
  readonly table?: string;
  readonly columns: ReadonlyMap<string, string>;
  /** The resource that a property refers to by the id of an item, by property. */
  readonly references: ReadonlyMap<string, string>;
  /** The properties that sum or count items at each read, as the rules read what they ask. */
  readonly totals: ReadonlyMap<string, Json>;
  readonly numbers: ReadonlyMap<string, NumberSpecification>;
  /** Whose items the resource puts into groups, if it does. */
  readonly groups?: GroupSpecification;
  /** Whose changes the resource tells of, if it does. */
  readonly history?: History;
  /** At whose items the files lie that its items are, if they are files. */
  readonly files?: ItemFiles;
  readonly own?: OwnSpecification;
  /** Who sees a property, for those that not everybody sees. */
  readonly seen: ReadonlyMap<string, Admitted>;
  readonly state?: string;
  readonly actions: ReadonlyMap<string, Transition>;
  readonly receive: ReadonlyMap<string, string>;
  readonly send: ReadonlyMap<string, string>;
  /** Whether somebody outside must send a received message, by the address of its channel. */
  readonly required: ReadonlyMap<string, boolean>;
  readonly hooks: ReadonlyMap<string, string>;
  /** The bindings of hooks to rules, as the rules read them. */
  readonly ruleBindings: ReadonlyMap<string, Json>;
}

export const optionalText = (value: Json | undefined, name: string): Record<string, string> => {
  const found = memberOf(value, name);
  return typeof found === "string" ? { [name]: found } : {};
};

export const delegatesOf = (value: Json | undefined): Delegates => ({
  ...optionalText(value, "driving"),
  ...optionalText(value, "usecase"),
  ...optionalText(value, "driven"),
});

export const textsOf = (value: Json | undefined): ReadonlyMap<string, string> =>
  new Map(membersOf(value).map(([name, text]) => [name, textOf(text)]));

/** What a weave file says of one resource, once the schema of the file has taken its form. */
export const specialOf = (value: Json): Special => ({
  ...delegatesOf(value),
  ...optionalText(value, "table"),
  ...optionalText(value, "state"),
  columns: textsOf(memberOf(value, "columns")),
  references: textsOf(memberOf(value, "references")),
  totals: new Map(membersOf(memberOf(value, "totals"))),
  numbers: new Map(membersOf(memberOf(value, "numbers")).map(([name, number]) => [name, numberOf(number)])),
  ...groupsIn(memberOf(value, "groups")),
  ...historyIn(memberOf(value, "history")),
  ...itemFilesIn(memberOf(value, "files")),
  ...ownIn(memberOf(value, "own")),
  seen: new Map(membersOf(memberOf(value, "seen")).map(([name, who]) => [name, admittedOf(who)])),
  actions: new Map(
    membersOf(memberOf(value, "actions")).map(([name, action]) => [name, transitionOf(action)]),
  ),
  receive: textsOf(memberOf(value, "receive")),
  send: textsOf(memberOf(value, "send")),
  required: new Map(
    membersOf(memberOf(value, "required")).map(([address, isRequired]) => [address, isRequired === true]),
  ),
  hooks: textsOf(memberOf(value, "hooks")),
  ruleBindings: new Map(membersOf(memberOf(value, "ruleBindings"))),
});

const groupsIn = (value: Json | undefined): Pick<Special, "groups"> =>
  value === undefined ? {} : { groups: groupSpecificationOf(value) };

const ownIn = (value: Json | undefined): Pick<Special, "own"> =>
  value === undefined
    ? {}
    : {
        own: {
          by: textAt(value, "by"),
          ...optionalText(value, "name"),
          all: admittedOf(memberOf(value, "all")),
        },
      };

const numberOf = (value: Json): NumberSpecification => ({
  start: Number(memberOf(value, "start") ?? 1),
  ...optionalText(value, "form"),
  ...optionalText(value, "date"),
  states: listOfTexts(memberOf(value, "in")),
});

/** A single state stands for a list of one, as the Java build reads it. */
const transitionOf = (value: Json): Transition => {
  const from = memberOf(value, "from");
  return {
    from: isList(from) ? elementTextsOf(from) : [textOf(from)],
    to: textAt(value, "to"),
    set: textsOf(memberOf(value, "set")),
    ...dueIn(memberOf(value, "due")),
  };
};

/** The schema of the file lets it name one date alone. */
const dueIn = (value: Json | undefined): Pick<Transition, "due"> => {
  if (value === undefined) {
    return {};
  }
  const days = Number(memberOf(value, "days") ?? 0);
  const before = memberOf(value, "before");
  return before === undefined
    ? { due: { date: textOf(memberOf(value, "after") ?? memberOf(value, "on")), days } }
    : { due: { date: textOf(before), days: -days } };
};

import {
  isList,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  type Operation,
  Operations,
  type Resource,
  segmentOf,
} from "@de-braighter/hexagon-core";
import type { RolesByName } from "../persons-file.ts";
import { itemNamesOf } from "./item-names.ts";
import { refusalOf, type Step, saidTextOf } from "./step.ts";

/** What is known where a step stands: the application, the persons, and the items that the steps before name. */
export interface Known {
  readonly resources: ReadonlyMap<string, Resource>;
  readonly persons: RolesByName;
  /** The path of the resource of each item, by the item's name. */
  readonly pathsByItem: ReadonlyMap<string, string>;
}

/** A step, or undefined where it cannot be read, with what is wrong with it. */
export interface StepReading {
  readonly step?: Step;
  readonly problems: readonly string[];
}

/** Reads a step against the contract: a wrong name would make it pass or fail for the wrong reason. */
export const stepReadingOf = (says: JsonObject, position: number, known: Known): StepReading => {
  const person = saidTextOf(says, "as");
  const strangers =
    person !== undefined && !known.persons.has(person) ? [`there is no person ${person}`] : [];
  const target = targetOf(says, known);
  if (typeof target === "string") {
    return { problems: [...strangers, target] };
  }
  const { resource, operation, item } = target;
  const input = memberOf(says, "with") ?? {};
  const newName = saidTextOf(says, "name");
  const expected = memberOf(says, "then");
  const refusal = refusalOf(says);
  const problems = [
    ...strangers,
    ...inputProblemsOf(target, input, known),
    ...newNameProblemsOf(operation, newName, known),
    ...(expected === undefined ? [] : answerProblemsOf(target, expected, known)),
  ];
  const step: Step = {
    position,
    operation,
    resource,
    // The schema has judged what is entered as an object.
    input: input as JsonObject,
    ...(person === undefined ? {} : { person }),
    ...(item === undefined ? {} : { item }),
    ...(newName === undefined ? {} : { newName }),
    ...(expected === undefined ? {} : { expected }),
    ...(refusal === undefined ? {} : { refusal }),
  };
  return { step, problems };
};

/** What a step is about: a resource with one of its operations, and an item unless it is about all of them. */
interface Target {
  readonly resource: Resource;
  readonly operation: Operation;
  readonly item?: string;
}

/** The verbs that are about all items, and so name a resource. */
const VERBS_ON_ALL: ReadonlySet<string> = new Set([Operations.create, Operations.list].map(segmentOf));

/** The target of the step, or what is wrong with it. */
const targetOf = (says: JsonObject, known: Known): Target | string => {
  const verb = saidTextOf(says, "do") ?? "";
  const item = saidTextOf(says, "item");
  const path = item === undefined ? saidTextOf(says, "at") : known.pathsByItem.get(item);
  const isOnAll = VERBS_ON_ALL.has(verb);
  if (isOnAll === (item !== undefined) || (path === undefined && item === undefined)) {
    return `${verb} needs ${isOnAll ? "the path of a resource in 'at'" : "the name of an item in 'item'"}`;
  }
  if (path === undefined) {
    return `no step before names an item ${item}`;
  }
  const resource = known.resources.get(path);
  if (resource?.http !== true) {
    return `the contract has no resource ${path}`;
  }
  const operation = resource.operations.values().find((one) => segmentOf(one) === verb);
  if (operation === undefined) {
    return `the contract offers no ${verb} at ${path}`;
  }
  return { resource, operation, ...(item === undefined ? {} : { item }) };
};

const isSame = (one: Operation, other: Operation): boolean => one.name === other.name;

/** The names that a step may enter: a search, the properties of an item, or the input of an action. */
const inputNamesOf = ({ resource, operation }: Target): ReadonlyMap<string, Json> => {
  if (isSame(operation, Operations.list)) {
    return resource.parameters;
  }
  if (operation.takesItem) {
    return resource.properties;
  }
  return resource.actions.get(segmentOf(operation))?.input?.properties ?? new Map();
};

const inputProblemsOf = (target: Target, input: Json, known: Known): readonly string[] => {
  const names = inputNamesOf(target);
  return membersOf(input).flatMap(([name, value]) => [
    ...(names.has(name) ? [] : [`${segmentOf(target.operation)} takes no ${name}`]),
    ...itemProblemsOf(itemNamesOf(value), known),
  ]);
};

const newNameProblemsOf = (
  operation: Operation,
  newName: string | undefined,
  known: Known,
): readonly string[] => {
  if (newName === undefined) {
    return [];
  }
  return [
    ...(isSame(operation, Operations.create) ? [] : ["only a new item gets a name"]),
    ...(known.pathsByItem.has(newName) ? [`there is an item ${newName} already`] : []),
  ];
};

const answerProblemsOf = (target: Target, expected: Json, known: Known): readonly string[] => {
  const { resource, operation } = target;
  if (isSame(operation, Operations.delete)) {
    return ["a deletion answers nothing"];
  }
  if (isSame(operation, Operations.list) !== isList(expected)) {
    return [
      isList(expected) ? "'then' holds properties of the item" : "'then' of a list holds the names of items",
    ];
  }
  if (isList(expected)) {
    return itemProblemsOf(expected.map(String), known);
  }
  return membersOf(expected).flatMap(([name, value]) => [
    ...(resource.properties.has(name) ? [] : [`an item has no ${name}`]),
    ...itemProblemsOf(itemNamesOf(value), known),
  ]);
};

const itemProblemsOf = (names: readonly string[], known: Known): readonly string[] =>
  names.filter((name) => !known.pathsByItem.has(name)).map((name) => `no step before names an item ${name}`);

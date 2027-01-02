import type { Access } from "./access.ts";
import type { Admitted } from "./admitted.ts";
import type { Versioning } from "./contract-entry.ts";
import type { Input } from "./contract-operation.ts";
import type { Groups } from "./groups.ts";
import type { History } from "./history.ts";
import type { ItemFiles } from "./item-files.ts";
import type { Json, JsonObject } from "./json.ts";
import { type OperationSet, withCapitalOf } from "./operation.ts";
import type { Question } from "./question.ts";
import type { NumberSpecification, OwnSpecification, Transition } from "./special.ts";
import type { Together } from "./together.ts";

/** The parts that every resource takes, unless the weave file names others. */
export const DefaultPart = { driving: "rest", usecase: "crud", driven: "sql" } as const;
export type DefaultPart = (typeof DefaultPart)[keyof typeof DefaultPart];

/** Reserved physical column used by SQL adapters for conditional writes. */
export const REVISION_COLUMN = "__hexagon_revision";

/** The names of the three parts of a resource. */
export interface Parts {
  readonly driving: string;
  readonly usecase: string;
  readonly driven: string;
}

/** An action with what the contract lets the caller give, if anything. */
export interface Action extends Transition {
  readonly input?: Input;
  /** How one call does it with several items, where the contract offers that. */
  readonly together?: Together;
}

/** What a person hears when a rule says no, and the property or the input that it is about, if any. */
export interface Refusal {
  readonly property?: string;
  readonly message: string;
}

/** What a rule looks at: the item as it should become, the item as stored, and what the caller gives to an action. */
export interface RuleFacts {
  readonly proposed?: JsonObject;
  readonly stored?: JsonObject;
  readonly input?: JsonObject;
  /** What the rule asked of other items, by the name of its input. */
  readonly others?: JsonObject;
}

/** A rule said no: what the caller hears, and the properties or inputs that it is about. */
export class RuleRejection extends Error {
  readonly properties: readonly string[];

  constructor(message: string, properties: readonly string[]) {
    super(message);
    this.name = "RuleRejection";
    this.properties = properties;
  }
}

/** A property that no item stores: the sum or the count of other items, asked at each read. */
export interface Total {
  /** The path of the resource whose items are asked. */
  readonly asks: string;
  /** As the model writes it. */
  readonly description: string;
  readonly questionOf: (item: JsonObject) => Question;
}

/** A property whose value the application gives once: the next number of a row without gaps. */
export interface ConsecutiveNumber extends NumberSpecification {
  /** As the model writes it. */
  readonly description: string;
}

/** Whose an item is, as the resource declares it. */
export interface Own extends OwnSpecification {
  /** As the model writes it. */
  readonly description: string;
}

/** What the rules say of a binding of a hook to a rule. */
export interface RuleBinding {
  readonly name: string;
  /** The properties whose value the rule gives. */
  readonly outputs: ReadonlySet<string>;
  /** Whether the rule reads what is stored of the item. */
  readonly usesStored: boolean;
  /** What each input of the rule reads, as the decision archive records it, such as `proposed.months`. */
  readonly inputs: ReadonlyMap<string, string>;
  /** The path of the Boolean result that permits the write, or null when the rule only gives outputs. */
  readonly allow: string | null;
  /** The path of the result that each output property stores. */
  readonly paths: ReadonlyMap<string, string>;
  readonly refusal?: Refusal;
  /** Whether the rule records each decision in an archive, as a versioned decision may. */
  readonly isArchived: boolean;
  /** The properties of the proposal that the rule reads. */
  readonly proposedProperties: ReadonlySet<string>;
  /** The paths of the resources whose items the rule asks. */
  readonly asks: ReadonlySet<string>;
  /** What the rule wants to know of other items for these facts, by the name of its input. */
  readonly questionsOf: (facts: RuleFacts) => ReadonlyMap<string, Question>;
  /** The values that the rule gives its outputs for the facts; throws a RuleRejection when it says no. */
  readonly valuesOf: (facts: RuleFacts) => JsonObject;
}

/** Everything there is to know about one resource: its contract and the differences from the weave file. */
export interface Resource {
  readonly path: string;
  /** The name of the item schema, such as Customer. */
  readonly name: string;
  /** Whether the OpenAPI contract offers the resource; otherwise it lives on messages only. */
  readonly http: boolean;
  readonly operations: OperationSet;
  readonly schema: JsonObject;
  readonly properties: ReadonlyMap<string, Json>;
  readonly parameters: ReadonlyMap<string, JsonObject>;
  readonly countsTotal: boolean;
  readonly versioning: Versioning;
  /** Who may call which operation, by the operation's name. */
  readonly accesses: ReadonlyMap<string, Access>;
  /** What the contract says of an operation in words, by its name, where it says anything. */
  readonly words: ReadonlyMap<string, string>;
  /** The media types beside application/json that the contract declares for reading one item, in its order. */
  readonly documentTypes: readonly string[];
  readonly parts: Parts;
  readonly table: string;
  readonly columns: ReadonlyMap<string, string>;
  /** The path of the resource that a property refers to by the id of an item, by property. */
  readonly references: ReadonlyMap<string, string>;
  /** The properties that no item stores, by their name. */
  readonly totals: ReadonlyMap<string, Total>;
  /** The properties that hold a consecutive number, by their name. */
  readonly numbers: ReadonlyMap<string, ConsecutiveNumber>;
  /** Whose an item is, if each person sees only the own ones. */
  readonly own?: Own;
  /** Who sees the properties that not everybody sees, by their name. */
  readonly seen: ReadonlyMap<string, Admitted>;
  /** The groups that its items are, where nobody writes them. */
  readonly groups?: Groups;
  /** The changes that its items tell of, where nobody writes them. */
  readonly history?: History;
  /** At whose items the files lie that its items are, if they are files. */
  readonly files?: ItemFiles;
  readonly state?: string;
  readonly actions: ReadonlyMap<string, Action>;
  /** The operation to call, by channel. */
  readonly receive: ReadonlyMap<string, string>;
  /** Whether somebody outside must send a received message, by address, as the weave file says. */
  readonly required: ReadonlyMap<string, boolean>;
  /** The channel to send on, by the operation's name. */
  readonly send: ReadonlyMap<string, string>;
  /** The names of the hooks by their point. */
  readonly hookNames: ReadonlyMap<string, string>;
  readonly ruleBindings: ReadonlyMap<string, RuleBinding>;
}

/** As in the Java build, only a rule at this point asks for the revision that its stored item had. */
const BEFORE_UPDATE = "usecase.beforeUpdate";

/** Whether the store has to keep a revision of every item, for its rules or for the ETag. */
export const tracksRevision = (resource: Resource): boolean =>
  resource.versioning.answered || requiresRevision(resource);

/** Whether each update has to build on the stored item with its revision, since a rule reads it or gives a value. */
export const requiresRevision = (resource: Resource): boolean =>
  [...resource.ruleBindings].some(
    ([name, binding]) =>
      binding.outputs.size > 0 || (binding.usesStored && resource.hookNames.get(BEFORE_UPDATE) === name),
  );

/** Whether a rule of the resource asks the items of any, so that a write has to hold on to what it was told. */
export const asksOthers = (resource: Resource): boolean =>
  [...resource.ruleBindings.values()].some(({ asks }) => asks.size > 0);

/** The properties whose value a rule gives, also those that it gives on one write only. */
export const managedOutputsOf = (resource: Resource): ReadonlySet<string> =>
  new Set([...resource.ruleBindings.values()].flatMap((binding) => [...binding.outputs]).sort());

export const snakeCaseOf = (name: string): string =>
  name
    .replace(/([a-z0-9])([A-Z])/g, "$1_$2")
    .replaceAll("-", "_")
    .toLowerCase();

/** The last segment of a path, such as things of /api/things. */
export const lastSegmentOf = (path: string): string => path.slice(path.lastIndexOf("/") + 1);

/** The name of an item that only messages describe, from its path. */
export const itemNameOf = (path: string): string => withCapitalOf(lastSegmentOf(path));

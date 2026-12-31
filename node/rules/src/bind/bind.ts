import {
  type Action,
  type Bound,
  DefaultPart,
  type Entry,
  type Json,
  type Operation,
  Operations,
  type Others,
  type Parts,
} from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { type BoundRule, boundRuleOf, type CompiledRules } from "./binding-of.ts";
import { actionsBefore, pointsOf } from "./binding-points.ts";
import { checkExamples } from "./examples.ts";
import { isRequiredIn } from "./json-values.ts";
import { askedOf, ruleBindingOf, usesStored } from "./rule-binding.ts";
import { storedPropertiesOf } from "./source-reads.ts";
import { specificationOf } from "./specification.ts";
import { checkFilled, earlierActionsOf } from "./stored-inputs.ts";

const BEFORE_CREATE = "usecase.beforeCreate";
const BEFORE_UPDATE = "usecase.beforeUpdate";
const READ_HOOKS = ["driven.beforeRead", "driven.afterRead"];

/** What a resource gives its rules to bind against, as Java's Rules.bind receives it. */
export interface Resource {
  readonly entry: Entry;
  readonly parts: Parts;
  readonly hooks: ReadonlyMap<string, string>;
  readonly state: string | undefined;
  readonly transitions: ReadonlyMap<string, Action>;
  readonly others: Others;
}

const isDefault = (parts: Parts): boolean =>
  parts.usecase === DefaultPart.usecase && parts.driven === DefaultPart.driven;
const hasReadHooks = (hooks: ReadonlyMap<string, string>): boolean =>
  READ_HOOKS.some((point) => hooks.has(point));

function checkStored(resource: Resource, name: string, isBeforeAction: boolean): void {
  require(isDefault(resource.parts), "stored inputs require the default CRUD and SQL delegates");
  const isOnUpdate =
    isBeforeAction || pointsOf(resource.hooks, name).every((point) => point === BEFORE_UPDATE);
  require(isOnUpdate, "stored inputs require usecase.beforeUpdate");
  require(!hasReadHooks(
    resource.hooks,
  ), "stored inputs require an authoritative read without driven read hooks");
}

function checkOutputs(resource: Resource): void {
  require(isDefault(resource.parts), "managed outputs require the default CRUD and SQL delegates");
  const changes = resource.entry.operations
    .values()
    .some((operation) => operation.name === Operations.update.name || operation.isAction);
  require(!changes ||
    !hasReadHooks(resource.hooks), "managed outputs require an authoritative read without driven read hooks");
}

function checkedOf(
  rules: CompiledRules,
  resource: Resource,
  name: string,
  value: Json,
  actions: readonly Operation[],
): BoundRule {
  const specification = specificationOf(value);
  const { entry, state, transitions } = resource;
  const earlier = earlierActionsOf(entry, state, transitions, actions);
  const binding = boundRuleOf(rules, resource, specification, actions, earlier);
  const isBeforeAction = actions.length > 0;
  const asksRules = !isBeforeAction || resource.parts.usecase === DefaultPart.usecase;
  require(asksRules, "a rule on an action requires the default CRUD delegate");
  if (usesStored(binding)) {
    checkStored(resource, name, isBeforeAction);
  }
  if (askedOf(binding).size > 0) {
    require(isDefault(resource.parts), "inputs of other items require the default CRUD and SQL delegates");
  }
  if (binding.outputs.size > 0) {
    checkOutputs(resource);
  }
  checkExamples(binding, specification.checks, isBeforeAction);
  return binding;
}

function checkHooks(
  rules: CompiledRules,
  hooks: ReadonlyMap<string, string>,
  bindings: ReadonlyMap<string, Json>,
): void {
  for (const name of hooks.values()) {
    const isRule = rules.definitions.has(name) || rules.compositions.has(name);
    require(!isRule || bindings.has(name), `hook '${name}' needs a rule binding`);
  }
}

/** The binding before a creation. Java finds none for a missing hook, also where a binding is named "". */
const createBindingOf = (
  { hooks }: Resource,
  bindings: ReadonlyMap<string, BoundRule>,
): BoundRule | undefined => {
  const name = hooks.get(BEFORE_CREATE);
  return name === undefined ? undefined : bindings.get(name);
};

/** Every required output that a rule manages must be given its value on create, by the rule of beforeCreate. */
function checkCreateOutputs(resource: Resource, bindings: ReadonlyMap<string, BoundRule>): void {
  if (!resource.entry.operations.has(Operations.create)) {
    return;
  }
  const outputs = [...bindings.values()].flatMap((binding) => [...binding.outputs.keys()]);
  const required = new Set(outputs.filter((property) => isRequiredIn(resource.entry, property)));
  for (const property of createBindingOf(resource, bindings)?.outputs.keys() ?? []) {
    required.delete(property);
  }
  require(required.size ===
    0, `required managed outputs must be initialized on create: [${[...required].sort().join(", ")}]`);
}

/** What a rule reads of the stored item must be there, unless handwritten code may fill what nothing else does. */
function checkStoredInputs(resource: Resource, bindings: ReadonlyMap<string, BoundRule>): void {
  const isDeclared =
    resource.parts.driving === DefaultPart.driving &&
    [...resource.hooks.values()].every((name) => bindings.has(name));
  if (!isDeclared || !resource.entry.operations.has(Operations.create)) {
    return;
  }
  const { entry, state, transitions, hooks } = resource;
  const createOutputs = new Set(createBindingOf(resource, bindings)?.outputs.keys());
  for (const [name, binding] of bindings) {
    const properties = [...binding.sources.values()].flatMap(storedPropertiesOf);
    checkFilled({ entry, state, transitions, createOutputs }, name, properties, actionsBefore(hooks, name));
  }
}

/** The bindings of one resource, or the first problem, as Java's Rules.bind throws it. */
export function bindingsOf(
  rules: CompiledRules,
  resource: Resource,
  specifications: ReadonlyMap<string, Json>,
): Bound {
  try {
    checkHooks(rules, resource.hooks, specifications);
    const bindings = new Map<string, BoundRule>();
    for (const [name, value] of specifications) {
      require([...resource.hooks.values()].includes(name), `rule binding '${name}' has no hook`);
      const actions = actionsBefore(resource.hooks, name);
      try {
        bindings.set(name, checkedOf(rules, resource, name, value, actions));
      } catch (failure) {
        throw failure instanceof InvalidRule
          ? new InvalidRule(`rule binding '${name}': ${failure.message}`)
          : failure;
      }
    }
    checkCreateOutputs(resource, bindings);
    checkStoredInputs(resource, bindings);
    return {
      bindings: new Map(
        [...bindings].map(([name, binding]) => [
          name,
          ruleBindingOf(binding, resource.others.path, rules.context),
        ]),
      ),
    };
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      return { problem: failure.message };
    }
    throw failure;
  }
}

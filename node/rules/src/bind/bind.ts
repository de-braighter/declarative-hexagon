import {
  type Bound,
  DefaultPart,
  type Entry,
  type Json,
  Operations,
  type Parts,
  type RuleBinding,
} from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { type BoundRule, boundRuleOf, type CompiledRules } from "./binding-of.ts";
import { inputDescriptionsOf, outputPathsOf } from "./descriptions.ts";
import { checkExamples } from "./examples.ts";
import { isBooleanAt, isRequiredIn, jsonAt } from "./json-values.ts";
import { readsStored, storedPropertiesOf } from "./sources.ts";
import { specificationOf } from "./specification.ts";

const POINTS: ReadonlySet<string> = new Set(["usecase.beforeCreate", "usecase.beforeUpdate"]);
const BEFORE_CREATE = "usecase.beforeCreate";
const BEFORE_UPDATE = "usecase.beforeUpdate";
const READ_HOOKS = ["driven.beforeRead", "driven.afterRead"];

/** What a resource gives its rules to bind against, as Java's Rules.bind receives it. */
export interface Resource {
  readonly entry: Entry;
  readonly parts: Parts;
  readonly hooks: ReadonlyMap<string, string>;
  readonly state: string | undefined;
}

const isDefault = (parts: Parts): boolean =>
  parts.usecase === DefaultPart.usecase && parts.driven === DefaultPart.driven;
const hasReadHooks = (hooks: ReadonlyMap<string, string>): boolean =>
  READ_HOOKS.some((point) => hooks.has(point));
const pointsOf = (hooks: ReadonlyMap<string, string>, name: string): string[] =>
  [...hooks].filter(([, hook]) => hook === name).map(([point]) => point);

function checkStored(resource: Resource, name: string): void {
  require(isDefault(resource.parts), "stored inputs require the default CRUD and SQL delegates");
  const isOnUpdate = pointsOf(resource.hooks, name).every((point) => point === BEFORE_UPDATE);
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

const usesStored = (binding: BoundRule): boolean => [...binding.sources.values()].some(readsStored);

function checkedOf(rules: CompiledRules, resource: Resource, name: string, value: Json): BoundRule {
  const specification = specificationOf(value);
  const binding = boundRuleOf(rules, resource.entry, specification, resource.state);
  if (usesStored(binding)) {
    checkStored(resource, name);
  }
  if (binding.outputs.size > 0) {
    checkOutputs(resource);
  }
  checkExamples(binding, specification.checks);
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

function checkPoints(hooks: ReadonlyMap<string, string>, name: string): void {
  require([...hooks.values()].includes(name), `rule binding '${name}' has no hook`);
  for (const point of pointsOf(hooks, name)) {
    const isSupported = POINTS.has(point);
    require(isSupported, `rule binding '${name}' does not fit ${point}: only ${BEFORE_CREATE} and ${BEFORE_UPDATE} are supported`);
  }
}

/** Every required output that a rule manages must be given its value on create, by the rule of beforeCreate. */
function checkCreateOutputs(resource: Resource, bindings: ReadonlyMap<string, BoundRule>): void {
  if (!resource.entry.operations.has(Operations.create)) {
    return;
  }
  const outputs = [...bindings.values()].flatMap((binding) => [...binding.outputs.keys()]);
  const required = new Set(outputs.filter((property) => isRequiredIn(resource.entry, property)));
  // Java looks up the binding of a missing hook as null and finds none, also where a binding is named "".
  const createHook = resource.hooks.get(BEFORE_CREATE);
  const create = createHook === undefined ? undefined : bindings.get(createHook);
  for (const property of create?.outputs.keys() ?? []) {
    required.delete(property);
  }
  require(required.size ===
    0, `required managed outputs must be initialized on create: [${[...required].sort().join(", ")}]`);
  checkStoredInputs(resource, bindings, create);
}

/** What a rule reads of the stored item must be there from the start. */
function checkStoredInputs(
  resource: Resource,
  bindings: ReadonlyMap<string, BoundRule>,
  create: BoundRule | undefined,
): void {
  if (![...resource.hooks.values()].every((name) => bindings.has(name))) {
    return; // Handwritten code may fill what no rule does.
  }
  for (const [name, binding] of bindings) {
    const properties = new Set([...binding.sources.values()].flatMap(storedPropertiesOf));
    for (const property of [...properties].sort()) {
      const schema = resource.entry.properties.get(property);
      const isFilled =
        !isBooleanAt(schema, "readOnly") ||
        jsonAt(schema, "default") !== undefined ||
        property === "id" ||
        property === resource.state ||
        create?.outputs.has(property) === true;
      require(isFilled, `rule binding '${name}': nothing fills 'stored.${property}' when an item is created`);
    }
  }
}

/** What the core keeps of a binding. */
export const ruleBindingOf = (binding: BoundRule): RuleBinding => ({
  name: binding.name,
  outputs: new Set(binding.outputs.keys()),
  usesStored: usesStored(binding),
  inputs: inputDescriptionsOf(binding),
  allow: binding.allow,
  paths: outputPathsOf(binding),
});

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
      checkPoints(resource.hooks, name);
      try {
        bindings.set(name, checkedOf(rules, resource, name, value));
      } catch (failure) {
        throw failure instanceof InvalidRule
          ? new InvalidRule(`rule binding '${name}': ${failure.message}`)
          : failure;
      }
    }
    checkCreateOutputs(resource, bindings);
    return { bindings: new Map([...bindings].map(([name, binding]) => [name, ruleBindingOf(binding)])) };
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      return { problem: failure.message };
    }
    throw failure;
  }
}

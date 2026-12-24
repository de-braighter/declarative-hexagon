import { areEqualTypes } from "./branches.ts";
import { require } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { bindingsOfInputs, run } from "./run.ts";
import { Kind, type Type } from "./type.ts";
import { booleanOf, textOf, type Value } from "./value.ts";
import type { VersionedRules } from "./versioned-rules.ts";

/** A checked selector and the pinned versions it may run, as Java's VersionedPlan holds them. */
export interface VersionedPlan {
  readonly selector: Plan;
  readonly versions: ReadonlyMap<string, Plan>;
  readonly inputs: ReadonlyMap<string, Type>;
  readonly release: string;
}

const isClosedText = (type: Type | null): boolean =>
  type !== null && type.kind === Kind.string && !type.nullable && type.choices.length > 0;

/** Whether two maps of inputs hold the same names with equal types, in any order, as Java's Map.equals does. */
function haveEqualInputs(first: ReadonlyMap<string, Type>, second: ReadonlyMap<string, Type>): boolean {
  if (first.size !== second.size) {
    return false;
  }
  return [...first].every(([name, type]) => {
    const other = second.get(name);
    return other !== undefined && areEqualTypes(type, other);
  });
}

/** The selector's inputs, then each input of the versions that the selector does not read, of one type each. */
function inputsOf(selector: Plan, versions: ReadonlyMap<string, Plan>): Map<string, Type> {
  const proposal = [...versions.values()][0]?.inputs ?? new Map<string, Type>();
  for (const [name, version] of versions) {
    const isCompatible = haveEqualInputs(version.inputs, proposal);
    require(isCompatible, `incompatible predicate input contracts for '${name}'`);
  }
  const inputs = new Map(selector.inputs);
  for (const [name, type] of proposal) {
    const shared = inputs.get(name);
    require(shared === undefined || areEqualTypes(shared, type), `incompatible selector input '${name}'`);
    inputs.set(name, type);
  }
  return inputs;
}

/** The selector of a release by its name, with the versions its enumeration offers, each one pinned. */
export function selectorOf(release: VersionedRules, name: string): VersionedPlan {
  const selector = release.definitions.get(name);
  require(selector !== undefined, `unknown version selector '${name}'`);
  require(isClosedText(selector.returns), `selector must declare a closed string enumeration: ${name}`);
  const versions = new Map<string, Plan>();
  const versionsByFolded = new Map<string, string>([[name.toLowerCase(), name]]);
  for (const candidate of selector.returns?.choices ?? []) {
    const version = release.definitions.get(candidate);
    require(release.pins.has(candidate) && version !== undefined, `unregistered version '${candidate}'`);
    // Java's generated path writes one class per version and one for the selector, so names that differ in case
    // alone would clash there.
    const other = versionsByFolded.get(candidate.toLowerCase());
    const isNewName = other === undefined;
    require(isNewName, `names of a selector and its versions that differ in case alone: '${other}' and '${candidate}'`);
    versionsByFolded.set(candidate.toLowerCase(), candidate);
    versions.set(candidate, version);
  }
  return { selector, versions, inputs: inputsOf(selector, versions), release: release.release };
}

const argumentsOf = (plan: Plan, facts: ReadonlyMap<string, Value>): Map<string, Value> =>
  new Map([...plan.inputs.keys()].map((name) => [name, facts.get(name) ?? null]));

/** Runs the selector, then only the version it selects, and answers the version, its verdict and the facts. */
export function runVersioned(plan: VersionedPlan, facts: ReadonlyMap<string, Value>): Value {
  const checked = bindingsOfInputs(plan.inputs, facts);
  const version = textOf(run(plan.selector, argumentsOf(plan.selector, checked)));
  const selected = plan.versions.get(version);
  require(selected !== undefined, `unknown selected rule version '${version}'`);
  const allowed = booleanOf(run(selected, argumentsOf(selected, checked)));
  return new Map<string, Value>([
    ["version", version],
    ["allowed", allowed],
    ["release", plan.release],
    ["facts", checked],
  ]);
}

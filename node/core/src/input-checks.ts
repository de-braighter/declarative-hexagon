import { hookPointOf } from "./hook-point.ts";
import { elementsOf, isSameJson, isTrueAt, type Json, memberOf, membersOf } from "./json.ts";
import { operationNamed } from "./operation.ts";
import { DefaultPart } from "./resource.ts";
import type { ResourceReading } from "./resource-checks.ts";
import { typeOf } from "./schema-type.ts";
import type { Transition } from "./special.ts";

/** Every input has to arrive somewhere: in a property that only actions write, or in a hook. */
export const checkInput = (
  reading: ResourceReading,
  action: string,
  transition: Transition,
  inputs: ReadonlyMap<string, Json>,
): void => {
  const where = `${reading.path}: action '${action}'`;
  for (const [target, name] of transition.set) {
    const problem = setProblemOf(reading, target, name, inputs.get(name));
    if (problem !== undefined) {
      reading.problems.push(`${where}: set: ${problem}`);
    }
  }
  const operation = operationNamed(action);
  const { hooks, ruleBindings } = reading.special;
  const names = [...hooks]
    .filter(([key]) => hookPointOf(key)?.operation.name === operation.name)
    .map(([, name]) => name);
  // A rule says what it reads, handwritten code does not.
  const isHandwritten =
    reading.parts.usecase !== DefaultPart.usecase || names.some((name) => !ruleBindings.has(name));
  const used = new Set([
    ...transition.set.values(),
    ...names.flatMap((name) => actionInputsOf(ruleBindings.get(name))),
  ]);
  for (const name of inputs.keys()) {
    if (!isHandwritten && !used.has(name)) {
      reading.problems.push(`${where}: nothing uses the input '${name}', neither set nor a hook`);
    }
  }
};

/** The inputs of an action that a rule binding names as sources. */
const actionInputsOf = (binding: Json | undefined): readonly string[] =>
  membersOf(memberOf(binding, "inputs"))
    .flatMap(([, source]) => [
      source,
      ...elementsOf(memberOf(source, "first")),
      ...comparedSourcesOf(memberOf(source, "where")),
    ])
    .filter((source) => typeof source === "string")
    .filter((source) => source.startsWith(ACTION_INPUT))
    .map((source) => source.slice(ACTION_INPUT.length));

/** The sources that the conditions of a question to other items compare with. */
const comparedSourcesOf = (where: Json | undefined): readonly Json[] =>
  membersOf(where).flatMap(([, wanted]) => [wanted, ...membersOf(wanted).map(([, source]) => source)]);

const ACTION_INPUT = "input.";

const setProblemOf = (
  reading: ResourceReading,
  target: string,
  name: string,
  input: Json | undefined,
): string | undefined => {
  const property = reading.entry.properties.get(target);
  if (input === undefined) {
    return `the request body of the contract has no property '${name}'`;
  }
  if (property === undefined) {
    return `the contract has no property '${target}'`;
  }
  if (target === "id" || target === reading.special.state || !isTrueAt(property, "readOnly")) {
    return `'${target}' must be a read-only property, but neither the id nor the state`;
  }
  const values = memberOf(property, "enum");
  const isOtherEnum = values !== undefined && !isSameJson(values, memberOf(input, "enum"));
  return typeOf(input) !== typeOf(property) || isOtherEnum
    ? `'${name}' has other values than '${target}'`
    : undefined;
};

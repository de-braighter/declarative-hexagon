import { hookPointOf, Layer, QUERY_HOOK, type Resource } from "@de-braighter/hexagon-core";
import { type Hook, isRuleCheck } from "@de-braighter/hexagon-flow";

/**
 * The problems of the hooks that Java's weaver names too: a name that is neither a rule nor handwritten code, and
 * a name that is both.
 */
export const hookProblemsOf = (
  resource: Resource,
  hooksByName: ReadonlyMap<string, Hook>,
): readonly string[] =>
  [...resource.hookNames]
    .filter(([key]) => hookPointOf(key) !== undefined)
    .flatMap(([, name]) => hookProblemOf(resource, name, hooksByName));

const hookProblemOf = (
  resource: Resource,
  name: string,
  hooksByName: ReadonlyMap<string, Hook>,
): readonly string[] => {
  const isRule = resource.ruleBindings.has(name);
  if (isRule && hooksByName.has(name)) {
    return [`${resource.path}: hook '${name}' has a rule binding and a registered hook`];
  }
  if (!isRule && !hooksByName.has(name)) {
    // Java names the known ones as a TreeSet prints them, sorted by their code units.
    return [
      `${resource.path}: hook '${name}' is not registered, known are [${[...hooksByName.keys()].sort().join(", ")}]`,
    ];
  }
  return [];
};

/**
 * The hooks that this build does not run yet: the query hook, a hook of the driving adapter, and a rule anywhere
 * but before a create or an update in the use case, or one that reads the stored item, gives outputs or records
 * its decisions.
 */
export const hookRefusalsOf = (resource: Resource): readonly string[] =>
  [...resource.hookNames]
    .filter(([key, name]) => !isServedHook(resource, key, name))
    .map(([key, name]) => `${resource.path}: the hook '${name}' at ${key}`);

const isServedHook = (resource: Resource, key: string, name: string): boolean => {
  const point = hookPointOf(key);
  if (key === QUERY_HOOK || point === undefined || point.layer === Layer.driving) {
    return false;
  }
  return !resource.ruleBindings.has(name) || isRuleCheck(resource, key, name);
};

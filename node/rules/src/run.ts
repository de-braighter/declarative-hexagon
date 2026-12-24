import { evaluate } from "./evaluate.ts";
import { InvalidRule, require } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { type Type, validate } from "./type.ts";
import { booleanOf, type Value } from "./value.ts";

/** The facts checked against a map of input types, exactly these names, as Java's Kernel.bind checks them. */
export function bindingsOfInputs(
  inputs: ReadonlyMap<string, Type>,
  facts: ReadonlyMap<string, Value>,
): Map<string, Value> {
  const names = [...inputs.keys()];
  const isExact = facts.size === names.length && names.every((name) => facts.has(name));
  require(isExact, `expected exactly these inputs: [${names.join(", ")}]`);
  const bindings = new Map<string, Value>();
  for (const [name, type] of inputs) {
    const fact = facts.get(name) ?? null;
    try {
      validate(type, fact);
    } catch (failure) {
      throw failure instanceof InvalidRule ? new InvalidRule(`${name}: ${failure.message}`) : failure;
    }
    bindings.set(name, fact);
  }
  return bindings;
}

export const bindingsOf = (plan: Plan, facts: ReadonlyMap<string, Value>): Map<string, Value> =>
  bindingsOfInputs(plan.inputs, facts);

/** Runs a compiled rule on its facts: contracts, guard, derivations in order, value and return contract. */
export function run(plan: Plan, facts: ReadonlyMap<string, Value>): Value {
  const bindings = bindingsOf(plan, facts);
  require(plan.guard === null || booleanOf(evaluate(plan.guard, bindings)), "outside domain");
  for (const [name, expression] of plan.derives) {
    bindings.set(name, evaluate(expression, bindings));
  }
  const value = evaluate(plan.body, bindings);
  const result = plan.finish === null ? value : evaluate(plan.finish, new Map([["acc", value]]));
  if (plan.returns !== null) {
    validate(plan.returns, result);
  }
  return result;
}

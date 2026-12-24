import { evaluate } from "./evaluate.ts";
import { InvalidRule, require } from "./invalid.ts";
import type { Plan } from "./plan.ts";
import { validate } from "./type.ts";
import { booleanOf, type Value } from "./value.ts";

export function bindingsOf(plan: Plan, facts: ReadonlyMap<string, Value>): Map<string, Value> {
  const names = [...plan.inputs.keys()];
  const isExact = facts.size === names.length && names.every((name) => facts.has(name));
  require(isExact, `expected exactly these inputs: [${names.join(", ")}]`);
  const bindings = new Map<string, Value>();
  for (const [name, type] of plan.inputs) {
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

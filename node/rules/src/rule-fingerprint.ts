import { type Data, mappingIn } from "./document.ts";
import { fingerprintOf } from "./fingerprint.ts";
import type { Plan } from "./plan.ts";
import { Kind, type Type } from "./type.ts";

/** A resolved type in the form of Java's VersionedRules.contract: every flag and count as its text. */
function contractDataOf(type: Type): Data {
  const contract = new Map<string, Data>([
    ["kind", type.kind.toUpperCase()],
    ["nullable", String(type.nullable)],
    ["fields", new Map([...type.fields].map(([name, field]) => [name, contractDataOf(field)]))],
    // Java sorts the required names as texts, by UTF-16 code units, as the default sort of JavaScript does.
    ["required", [...type.required].sort()],
  ]);
  if (type.item !== null) {
    contract.set("item", contractDataOf(type.item));
  }
  contract.set("choices", [...type.choices]);
  const optionals: readonly [string, string | number | null][] = [
    ["minimum", type.minimum],
    ["maximum", type.maximum],
    ["minLength", type.minLength],
    ["maxLength", type.maxLength],
  ];
  for (const [name, bound] of optionals) {
    if (bound !== null) {
      contract.set(name, String(bound));
    }
  }
  contract.set("additionalProperties", String(type.additionalProperties));
  contract.set("streamable", String(type.streamable));
  return contract;
}

const isReference = (spec: Data | undefined): boolean => typeof spec === "string" && spec.includes("#");

/**
 * The fingerprint of a compiled rule, as Java's VersionedRules gives it. A rule without a schema reference is
 * hashed as its mapping, so the pins of the exploration hold; a reference also pins the type it resolves to.
 */
export function ruleFingerprintOf(source: ReadonlyMap<string, Data>, plan: Plan): string {
  const contracts = new Map<string, Data>();
  for (const [name, spec] of mappingIn(source.get("inputs"), "inputs")) {
    const type = plan.inputs.get(name);
    if (isReference(spec) && type !== undefined) {
      contracts.set(`input:${name}`, contractDataOf(type));
    }
  }
  if (isReference(source.get("returns")) && plan.returns !== null) {
    contracts.set("returns", contractDataOf(plan.returns));
  }
  if (contracts.size === 0) {
    return fingerprintOf(source);
  }
  return fingerprintOf(
    new Map<string, Data>([
      ["rule", source],
      ["contracts", contracts],
    ]),
  );
}

/** Whether a rule may be a pinned version: it returns a boolean that is not nullable. */
export const isPredicate = (plan: Plan): boolean =>
  plan.returns !== null && plan.returns.kind === Kind.boolean && !plan.returns.nullable;

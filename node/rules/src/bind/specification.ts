import { type Json, membersOf } from "@de-braighter/hexagon-core";
import { isObject, jsonAt } from "./json-values.ts";

/** One example of a binding that the start runs: a proposal, what is stored, and the expected verdict and outputs. */
export interface Example {
  readonly proposed: Json;
  readonly stored?: Json;
  readonly allowed: boolean;
  readonly outputs: { readonly [name: string]: Json };
}

/** A binding of the weave file, as Java's Rules.Binding reads it once the weave file's schema has checked its form. */
export interface Specification {
  readonly rule?: string;
  readonly composition?: string;
  readonly selector?: string;
  readonly inputs: ReadonlyMap<string, Json>;
  readonly allow?: string;
  readonly store: ReadonlyMap<string, string>;
  readonly checks: readonly Example[];
}

const optionalText = (value: Json, name: string): Record<string, string> => {
  const member = jsonAt(value, name);
  return typeof member === "string" ? { [name]: member } : {};
};

const entriesOf = (value: Json | undefined): readonly (readonly [string, Json])[] => membersOf(value);

function exampleOf(value: Json): Example {
  const stored = jsonAt(value, "stored");
  const outputs = jsonAt(value, "outputs");
  return {
    proposed: jsonAt(value, "proposed") ?? null,
    ...(stored === undefined || stored === null ? {} : { stored }),
    allowed: jsonAt(value, "allowed") === true,
    outputs: isObject(outputs) ? outputs : {},
  };
}

export function specificationOf(value: Json): Specification {
  const checks = jsonAt(value, "checks");
  return {
    ...optionalText(value, "rule"),
    ...optionalText(value, "composition"),
    ...optionalText(value, "selector"),
    ...optionalText(value, "allow"),
    inputs: new Map(entriesOf(jsonAt(value, "inputs"))),
    store: new Map(entriesOf(jsonAt(value, "store")).map(([property, path]) => [property, String(path)])),
    checks: Array.isArray(checks) ? checks.map(exampleOf) : [],
  };
}

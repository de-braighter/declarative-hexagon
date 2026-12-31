import { type Json, membersOf, type Refusal } from "@de-braighter/hexagon-core";
import { isObject, jsonAt, textAt } from "./json-values.ts";

/** What a rule can look at: the item as it should become, the item as it is, and what the caller gives to an action. */
export interface Facts {
  readonly proposed?: Json;
  readonly stored?: Json;
  readonly input?: Json;
  /** What the rule asked of other items, by the name of its input. */
  readonly others?: Json;
}

/** One example of a binding that the start runs: what the rule looks at, and the expected verdict and outputs. */
export interface Example {
  readonly facts: Facts;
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
  readonly refusal?: Refusal;
  readonly checks: readonly Example[];
}

const optionalText = (value: Json, name: string): Record<string, string> => {
  const member = jsonAt(value, name);
  return typeof member === "string" ? { [name]: member } : {};
};

const entriesOf = (value: Json | undefined): readonly (readonly [string, Json])[] => membersOf(value);

const optionalFact = (example: Json, name: keyof Facts): Facts => {
  const fact = jsonAt(example, name);
  return fact === undefined || fact === null ? {} : { [name]: fact };
};

function exampleOf(value: Json): Example {
  const outputs = jsonAt(value, "outputs");
  return {
    facts: {
      ...optionalFact(value, "proposed"),
      ...optionalFact(value, "stored"),
      ...optionalFact(value, "input"),
      ...optionalFact(value, "others"),
    },
    allowed: jsonAt(value, "allowed") === true,
    outputs: isObject(outputs) ? outputs : {},
  };
}

export function specificationOf(value: Json): Specification {
  const checks = jsonAt(value, "checks");
  const refusal = jsonAt(value, "refusal");
  return {
    ...optionalText(value, "rule"),
    ...optionalText(value, "composition"),
    ...optionalText(value, "selector"),
    ...optionalText(value, "allow"),
    inputs: new Map(entriesOf(jsonAt(value, "inputs"))),
    store: new Map(entriesOf(jsonAt(value, "store")).map(([property, path]) => [property, String(path)])),
    ...(isObject(refusal)
      ? { refusal: { ...optionalText(refusal, "property"), message: textAt(refusal, "message") } }
      : {}),
    checks: Array.isArray(checks) ? checks.map(exampleOf) : [],
  };
}

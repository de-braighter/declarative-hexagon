import type { Entry } from "./contract-entry.ts";
import type { ApplicationFiles } from "./files.ts";
import type { Json, JsonObject } from "./json.ts";
import type { Action, Parts, RuleBinding, Total } from "./resource.ts";
import { Refused } from "./weave-file.ts";

/** The files of the rules beside a weave file, as absolute paths. */
export interface RuleFiles {
  readonly rules?: string;
  readonly compositions?: string;
  readonly pins?: string;
  readonly archive?: string;
  /** The schemas that rules may name, by their name, such as openapi. */
  readonly schemas: ReadonlyMap<string, string>;
  /** The fixed facts of the weave file, as it holds them. */
  readonly context: JsonObject;
  readonly weave: string;
  /** The files that all of these lie among. */
  readonly files: ApplicationFiles;
}

/** What binding the rules of one resource found: the bindings, or why they do not fit. */
export type Bound = { readonly bindings: ReadonlyMap<string, RuleBinding> } | { readonly problem: string };

/** What the rules of a resource may ask of others. */
export interface Others {
  /** The resource that a property of this one refers to, by the property. */
  readonly references: ReadonlyMap<string, string>;
  /** Every resource of the weave file with what the contract says of it, if the start keeps its items in tables. */
  readonly entries: ReadonlyMap<string, Entry>;
  readonly path: string;
}

/** What reading a total found: what it asks at each read, or why it does not fit. */
export type FoundTotal = { readonly total: Total } | { readonly problem: string };

/** The rules of one weave file, compiled. */
export interface Rules {
  bind(
    entry: Entry,
    parts: Parts,
    hooks: ReadonlyMap<string, string>,
    bindings: ReadonlyMap<string, Json>,
    state: string | undefined,
    actions: ReadonlyMap<string, Action>,
    others: Others,
  ): Bound;
  /**
   * Reads what a total asks, which has the form of an input of a rule.
   * @param type the type of the property in the contract, a whole or any number
   */
  total(
    entry: Entry,
    specification: Json,
    type: string,
    actions: ReadonlyMap<string, Action>,
    others: Others,
  ): FoundTotal;
}

/**
 * The port through which the declarations reach the rules, which live in their own package. It throws, as the
 * Java build does, when the files of the rules cannot be read.
 */
export type CompileRules = (files: RuleFiles) => Rules;

const NO_BINDINGS: Bound = { bindings: new Map() };

/** Without the package of the rules, a weave file may name no rules, and no hook may name a binding. */
export const compileNoRules: CompileRules = (files) => {
  if (files.rules !== undefined || files.compositions !== undefined || files.pins !== undefined) {
    throw new Refused(`${files.weave}: the rules need the package of the rules`);
  }
  return {
    bind: (_entry, _parts, _hooks, bindings) => {
      const [name] = bindings.keys();
      return name === undefined
        ? NO_BINDINGS
        : { problem: `rule binding '${name}' needs the package of the rules` };
    },
    total: () => ({ problem: "it needs the package of the rules" }),
  };
};

import { areEqualTypes } from "./branches.ts";
import { type Data, documentOf, mappingIn, sequenceIn, textIn } from "./document.ts";
import { InvalidRule, require } from "./invalid.ts";
import { checkName } from "./names.ts";
import type { Plan } from "./plan.ts";
import { bindingsOfInputs, run } from "./run.ts";
import type { Type } from "./type.ts";
import type { Value } from "./value.ts";

/** A checked graph of complete rules with its external facts, as Java's RuleComposition links it. */
export interface Composition {
  readonly root: string;
  /** The facts in the order the linker first reads them, with the type the rules read them as. */
  readonly inputs: ReadonlyMap<string, Type>;
  /** The reachable rules, each after the rules it reads. */
  readonly order: readonly Plan[];
}

const DEFINITION_MEMBERS = ["inputs", "root"];
/** The most rules that one composition may reach, as Java's RuleComposition bounds them. */
export const MAX_REACHED_RULES = 1_000;

/** The depth-first walk of the linker: it orders the rules and fixes the type of each fact at its first read. */
class Linker {
  readonly sources = new Map<string, Type>();
  readonly ordered = new Map<string, Plan>();
  private readonly visiting = new Set<string>();

  private readonly library: ReadonlyMap<string, Plan>;
  private readonly external: ReadonlySet<string>;

  constructor(library: ReadonlyMap<string, Plan>, external: ReadonlySet<string>) {
    this.library = library;
    this.external = external;
    for (const name of external) {
      checkName(name);
      require(!library.has(name), `ambiguous source '${name}'`);
    }
  }

  link(root: string): Composition {
    this.visit(root);
    const isEveryFactRead = this.sources.size === this.external.size;
    require(isEveryFactRead, "unused external source");
    this.requireNamesApartInCase();
    return { root, inputs: new Map(this.sources), order: [...this.ordered.values()] };
  }

  // The generated Java path writes one class per rule and refuses two whose names differ in case alone, so
  // every path refuses them (COMPOSITIONS.md P10). A name is ASCII, so lower case needs no locale.
  private requireNamesApartInCase(): void {
    const namesByFolded = new Map<string, string>();
    for (const name of this.ordered.keys()) {
      const other = namesByFolded.get(name.toLowerCase());
      require(other === undefined, `rule names that differ in case alone: '${other}' and '${name}'`);
      namesByFolded.set(name.toLowerCase(), name);
    }
  }

  private visit(name: string): Plan {
    const checked = this.ordered.get(name);
    if (checked !== undefined) {
      return checked;
    }
    require(!this.visiting.has(name), `cycle at rule '${name}'`);
    this.visiting.add(name);
    // Counted before the walk goes deeper, so a long chain is refused before it can overflow the stack.
    const reached = this.visiting.size + this.ordered.size;
    require(reached <= MAX_REACHED_RULES, `a composition reaches more than ${MAX_REACHED_RULES} rules`);
    const rule = this.library.get(name);
    require(rule !== undefined, `unknown rule '${name}'`);
    require(rule.name === name, `library key does not match rule name '${name}'`);
    for (const [input, expected] of rule.inputs) {
      const supplied = this.external.has(input) ? this.factType(input, expected) : this.declaredResult(input);
      require(areEqualTypes(expected, supplied), `incompatible source '${input}' for rule '${name}'`);
    }
    this.visiting.delete(name);
    this.ordered.set(name, rule);
    return rule;
  }

  private factType(input: string, expected: Type): Type {
    const previous = this.sources.get(input);
    if (previous !== undefined) {
      return previous;
    }
    this.sources.set(input, expected);
    return expected;
  }

  private declaredResult(input: string): Type {
    const rule = this.visit(input);
    require(rule.returns !== null, `rule '${rule.name}' needs a declared return contract`);
    return rule.returns;
  }
}

/** Links the named rules below a root, with the names of the facts that the caller gives. */
export const linkComposition = (
  library: ReadonlyMap<string, Plan>,
  root: string,
  external: ReadonlySet<string>,
): Composition => new Linker(library, external).link(root);

function externalOf(inputs: readonly Data[]): Set<string> {
  const external = new Set<string>();
  for (const input of inputs) {
    const fact = textIn(input, "input name");
    checkName(fact);
    require(!external.has(fact), `duplicate input '${fact}'`);
    external.add(fact);
  }
  return external;
}

function compositionOf(name: string, value: Data, library: ReadonlyMap<string, Plan>): Composition {
  checkName(name);
  const definition = mappingIn(value, name);
  const members = [...definition.keys()].sort();
  const hasItsMembers =
    members.length === DEFINITION_MEMBERS.length &&
    members.every((member, position) => member === DEFINITION_MEMBERS[position]);
  require(hasItsMembers, "expected root and inputs");
  const external = externalOf(sequenceIn(definition.get("inputs"), "inputs"));
  return linkComposition(library, textIn(definition.get("root"), "root"), external);
}

/** Reads a composition document `{name: {root, inputs: [fact, ...]}}` and links each to the library. */
export function compositionsOf(
  source: string,
  library: ReadonlyMap<string, Plan>,
): ReadonlyMap<string, Composition> {
  const definitions = documentOf(source);
  require(definitions.size > 0, "expected named compositions");
  const compositions = new Map<string, Composition>();
  for (const [name, value] of definitions) {
    try {
      compositions.set(name, compositionOf(name, value, library));
    } catch (failure) {
      throw failure instanceof InvalidRule
        ? new InvalidRule(`Composition '${name}': ${failure.message}`)
        : failure;
    }
  }
  return compositions;
}

/** Runs every reachable rule once, in order, on the facts and the results it reads; answers the root's result. */
export function runComposition(composition: Composition, facts: ReadonlyMap<string, Value>): Value {
  const values = bindingsOfInputs(composition.inputs, facts);
  for (const rule of composition.order) {
    const argumentsByName = new Map([...rule.inputs.keys()].map((name) => [name, values.get(name) ?? null]));
    values.set(rule.name, run(rule, argumentsByName));
  }
  return values.get(composition.root) ?? null;
}

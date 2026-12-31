import {
  type Action,
  type ApplicationFile,
  type Entry,
  type JsonObject,
  type Operation,
  type Refusal,
  segmentOf,
} from "@de-braighter/hexagon-core";
import type { Composition } from "../compositions.ts";
import { require } from "../invalid.ts";
import type { Plan } from "../plan.ts";
import { Kind, recordType, scalarType, type Type } from "../type.ts";
import { selectorOf, type VersionedPlan } from "../versioned-plan.ts";
import type { VersionedRules } from "../versioned-rules.ts";
import { isBooleanAt } from "./json-values.ts";
import { outputPropertyOf } from "./output-properties.ts";
import { type RuleOutput, selectedTypeOf } from "./outputs.ts";
import type { Source } from "./source.ts";
import { sortedOf } from "./source-reads.ts";
import { type Surroundings, sourceOf } from "./sources.ts";
import type { Specification } from "./specification.ts";

/** The rules of one weave file, compiled, and what their bindings read: the context and the archive. */
export interface CompiledRules {
  readonly definitions: ReadonlyMap<string, Plan>;
  readonly compositions: ReadonlyMap<string, Composition>;
  readonly versions?: VersionedRules;
  readonly context: JsonObject;
  readonly weave: ApplicationFile;
  readonly archive?: string;
}

/** A binding checked against the contract: what each input reads, the verdict, the outputs and what runs. */
export interface BoundRule {
  readonly name: string;
  readonly sources: ReadonlyMap<string, Source>;
  readonly plan?: Plan;
  readonly composition?: Composition;
  readonly versioned?: VersionedPlan;
  readonly documents?: ReadonlyMap<string, string>;
  readonly allow: string | null;
  readonly outputs: ReadonlyMap<string, RuleOutput>;
  readonly refusal?: Refusal;
  /** The folder of the decision archive, which only a versioned decision is recorded in. */
  readonly archive?: string;
}

const ROOT = "$";
const ALLOWED = "allowed";
const EVIDENCE = "evidence";

/** What a binding runs, and the contract of its result and of its inputs. */
interface Selection {
  readonly name: string;
  readonly result: Type;
  readonly inputs: ReadonlyMap<string, Type>;
  readonly runs: Pick<BoundRule, "plan" | "composition" | "versioned" | "documents">;
}

/** The result of a versioned decision, as Java's VersionedPlan types it, with its evidence when it is archived. */
function versionedResultOf(versioned: VersionedPlan, isArchived: boolean): Type {
  const fields = new Map<string, Type>([
    ["version", versioned.selector.returns ?? scalarType(Kind.string)],
    [ALLOWED, scalarType(Kind.boolean)],
    ["release", scalarType(Kind.string)],
    ["facts", recordType(versioned.inputs)],
  ]);
  if (isArchived) {
    fields.set(EVIDENCE, scalarType(Kind.string));
  }
  return recordType(fields);
}

function runsOf(plan: Plan | undefined, composition: Composition | undefined): Selection["runs"] {
  if (plan !== undefined) {
    return { plan };
  }
  return composition === undefined ? {} : { composition };
}

function selectionOf(rules: CompiledRules, specification: Specification): Selection {
  const { rule, composition, selector } = specification;
  const selected = [rule, composition, selector].filter((name) => name !== undefined).length;
  require(selected === 1, "expected exactly one rule, composition or selector");
  const plan = rule === undefined ? undefined : rules.definitions.get(rule);
  const linked = composition === undefined ? undefined : rules.compositions.get(composition);
  require(rule === undefined || plan !== undefined, `unknown rule '${rule}'`);
  require(composition === undefined || linked !== undefined, `unknown composition '${composition}'`);
  require(selector === undefined || rules.versions !== undefined, "version selectors require trusted pins");
  if (selector !== undefined && rules.versions !== undefined) {
    const versioned = selectorOf(rules.versions, selector);
    const result = versionedResultOf(versioned, rules.archive !== undefined);
    return {
      name: selector,
      result,
      inputs: versioned.inputs,
      runs: { versioned, documents: rules.versions.documents },
    };
  }
  const root = plan ?? linked?.order.at(-1);
  require(root !== undefined, "expected exactly one rule, composition or selector");
  const result = root.returns ?? (root.finish ?? root.body).type;
  const inputs = plan?.inputs ?? linked?.inputs ?? new Map();
  return { name: rule ?? composition ?? "", result, inputs, runs: runsOf(plan, linked) };
}

/** The path of the verdict: `allowed` for a versioned decision, the root for a rule that stores nothing. */
function allowOf(specification: Specification, isVersioned: boolean): string | null {
  if (isVersioned) {
    const isAllowed = specification.allow === undefined || specification.allow === ALLOWED;
    require(isAllowed, "versioned binding requires allow: allowed");
    return ALLOWED;
  }
  return specification.allow ?? (specification.store.size === 0 ? ROOT : null);
}

/** The refusal stands at something that the caller can change. */
function checkRefusal(entry: Entry, refusal: Refusal | undefined, actions: readonly Operation[]): void {
  const property = refusal?.property;
  if (property === undefined) {
    return;
  }
  const offered =
    actions.length === 0
      ? [entry.properties]
      : actions.map((action) => entry.inputs.get(segmentOf(action))?.properties);
  const isKnown = offered.every(
    (properties) => properties?.has(property) === true && !isBooleanAt(properties.get(property), "readOnly"),
  );
  const what = actions.length === 0 ? "property that a caller can write" : "input of the action";
  require(isKnown, `refusal: '${property}' is no ${what}`);
}

/** One binding, checked as Java's Rules.bind checks it before the examples run. */
export function boundRuleOf(
  rules: CompiledRules,
  { entry, state, others }: Pick<Surroundings, "entry" | "others"> & { readonly state: string | undefined },
  specification: Specification,
  actions: readonly Operation[],
  transitions: ReadonlyMap<string, Action>,
): BoundRule {
  const selection = selectionOf(rules, specification);
  const isVersioned = selection.runs.versioned !== undefined;
  const allow = allowOf(specification, isVersioned);
  if (allow !== null) {
    const verdict = selectedTypeOf(selection.result, allow);
    require(verdict.kind === Kind.boolean, `a write hook requires a boolean result at '${allow}'`);
  }
  const expected = [...selection.inputs.keys()];
  const isExact =
    expected.length === specification.inputs.size && expected.every((name) => specification.inputs.has(name));
  require(isExact, `expected inputs [${[...expected].sort().join(", ")}]`);
  const around = { entry, context: rules.context, weave: rules.weave, actions, transitions, others };
  const sources = new Map<string, Source>();
  for (const [argument, source] of specification.inputs) {
    sources.set(
      argument,
      sourceOf(around, source, selection.inputs.get(argument) ?? scalarType(Kind.string)),
    );
  }
  const { refusal, store } = specification;
  const isOnlyDeciding = actions.length === 0 || store.size === 0;
  require(isOnlyDeciding, "a rule on an action only decides. What the action keeps stands under its 'set'");
  const hasVerdict = refusal === undefined || allow !== null;
  require(hasVerdict, "refusal: the rule only stores and never says no. Name its verdict with allow");
  checkRefusal(entry, refusal, actions);
  const outputs = new Map<string, RuleOutput>();
  for (const [property, path] of store) {
    outputs.set(property, outputPropertyOf(entry, state, property, path, selection.result));
  }
  return {
    name: selection.name,
    sources: sortedOf(sources),
    ...selection.runs,
    allow,
    outputs: sortedOf(outputs),
    ...(refusal === undefined ? {} : { refusal }),
    ...(isVersioned && rules.archive !== undefined ? { archive: rules.archive } : {}),
  };
}

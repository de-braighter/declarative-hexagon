import {
  type Action,
  type ApplicationFile,
  type Entry,
  fileBesideOf,
  type Json,
  type JsonObject,
  membersOf,
  type Operation,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { type JsonLogicProvider, jsonLogicProviderOf } from "../jsonlogic/provider.ts";
import { bindingsOfInputs } from "../run.ts";
import { Kind, scalarType, type Type } from "../type.ts";
import type { Value } from "../value.ts";
import { isBooleanAt, isRequiredIn, jsonAt, kindAt, scalarAt, textAt } from "./json-values.ts";
import { misfitOf } from "./rule-fit.ts";
import { isAlwaysGiven } from "./stored-inputs.ts";

/** Where a rule input comes from, as Java's RuleBinding.Kind names it. */
export const SourceKind = {
  proposed: "proposed",
  stored: "stored",
  input: "input",
  context: "context",
  jsonLogic: "jsonLogic",
} as const;
export type SourceKind = (typeof SourceKind)[keyof typeof SourceKind];

/** A property of the proposal or the stored item, an input of an action, a fixed fact of the weave file, or a JsonLogic calculation. */
export interface Source {
  readonly kind: SourceKind;
  readonly property: string;
  readonly value?: Value;
  readonly provider?: JsonLogicProvider;
  readonly arguments: ReadonlyMap<string, Source>;
}

/** What a source is read against: the contract's entry, the weave file's context and the weave file itself. */
export interface Surroundings {
  readonly entry: Entry;
  readonly context: JsonObject;
  readonly weave: ApplicationFile;
  /** The actions that the rule stands before, or none. */
  readonly actions: readonly Operation[];
  /** The actions that may have come before, since one may have set what the rule reads. */
  readonly transitions: ReadonlyMap<string, Action>;
}

const SOURCE = /^(proposed|stored|input|context)\.[^.]+$/;
const PROVIDER_SOURCE = /^(proposed|stored|context)\.[^.]+$/;
const KINDS_BY_SCHEMA_TYPE: ReadonlyMap<string, Kind> = new Map([
  ["string", Kind.string],
  ["boolean", Kind.boolean],
  ["integer", Kind.integer],
  ["number", Kind.number],
]);
// The decoder keeps a byte order mark, so the document's reader refuses it as Java's does.
const UTF8 = new TextDecoder("utf-8", { fatal: true, ignoreBOM: true });

const propertyOf = (source: string): string => source.slice(source.indexOf(".") + 1);

/** The source of one input of a rule, checked against the input's contract. */
export function sourceOf(around: Surroundings, specification: Json, expected: Type): Source {
  if (typeof specification === "string") {
    return namedSourceOf(around, specification, expected);
  }
  const location = textAt(specification, "jsonLogic");
  const contracts = new Map<string, Type>();
  const argumentsByName = new Map<string, Source>();
  for (const [name, argument] of membersOf(jsonAt(specification, "inputs"))) {
    const source = typeof argument === "string" ? argument : "";
    const contract = providerInputTypeOf(around, source);
    contracts.set(name, contract);
    argumentsByName.set(name, namedSourceOf(around, source, contract));
  }
  const provider = jsonLogicProviderOf(documentAt(around.weave, location), contracts, expected);
  return { kind: SourceKind.jsonLogic, property: location, provider, arguments: sortedOf(argumentsByName) };
}

function documentAt(weave: ApplicationFile, location: string): string {
  try {
    const { files, path } = fileBesideOf(weave, location);
    return UTF8.decode(files.bytesOf(path));
  } catch {
    throw new InvalidRule(`Cannot read JsonLogic document '${location}'`);
  }
}

/** The scalar type of a JsonLogic input: the type of its property, or of its fixed fact's value. */
function providerInputTypeOf(around: Surroundings, source: string): Type {
  require(PROVIDER_SOURCE.test(source), `invalid JsonLogic input source '${source}'`);
  const property = propertyOf(source);
  const isContext = source.startsWith("context.");
  const schema = isContext ? jsonAt(around.context, property) : around.entry.properties.get(property);
  require(schema !== undefined, `unknown JsonLogic input source '${source}'`);
  const type = isContext ? kindAt(around.context, property) : textAt(schema, "type");
  const kind = KINDS_BY_SCHEMA_TYPE.get(type);
  require(kind !== undefined, `Expected scalar JsonLogic input '${source}'`);
  return scalarType(kind);
}

function namedSourceOf(around: Surroundings, source: string, expected: Type): Source {
  require(SOURCE.test(source), `invalid rule input source '${source}'`);
  const property = propertyOf(source);
  if (source.startsWith("context.")) {
    require(jsonAt(around.context, property) !== undefined, `unknown context source '${source}'`);
    const value = scalarAt(around.context, property);
    bindingsOfInputs(new Map([[source, expected]]), new Map([[source, value]]));
    return { kind: SourceKind.context, property, value, arguments: new Map() };
  }
  if (source.startsWith("input.")) {
    require(around.actions.length > 0, `source '${source}' exists before an action only`);
    for (const action of around.actions) {
      requireInputFits(around.entry, action, source, expected);
    }
    return { kind: SourceKind.input, property, arguments: new Map() };
  }
  const isStored = source.startsWith("stored.");
  const isThere = isStored || around.actions.length === 0;
  require(isThere, `source '${source}' does not exist before an action, which proposes no item`);
  requireSchemaFits(around.entry, source, expected);
  if (isStored) {
    requireSetsFit(around.transitions, source, expected);
  }
  return { kind: isStored ? SourceKind.stored : SourceKind.proposed, property, arguments: new Map() };
}

function requireSchemaFits(entry: Entry, source: string, expected: Type): void {
  const property = propertyOf(source);
  const isStored = source.startsWith("stored.");
  const schema = entry.properties.get(property);
  const isOffered =
    schema !== undefined &&
    !isBooleanAt(schema, "nullable") &&
    !isBooleanAt(schema, isStored ? "writeOnly" : "readOnly") &&
    isRequiredIn(entry, property);
  const what = isStored ? "readable" : "writable";
  require(isOffered, `expected a required ${what} non-null source, got '${source}'`);
  const misfit = misfitOf(schema, expected, entry.schema);
  require(misfit === undefined, `source '${source}' ${misfit}`);
}

/** An action writes its input into the item as it came, so the rule meets what the input allows. */
function requireSetsFit(transitions: ReadonlyMap<string, Action>, source: string, expected: Type): void {
  for (const [action, { set, input }] of sortedOf(transitions)) {
    const name = set.get(propertyOf(source));
    const schema = name === undefined ? undefined : input?.properties.get(name);
    if (input !== undefined && schema !== undefined) {
      const misfit = misfitOf(schema, expected, input.schema);
      const setting = `the action '${action}' sets it from the input '${name}'`;
      require(misfit === undefined, `source '${source}': ${setting}, which ${misfit}`);
    }
  }
}

/** An input of an action that every call gives, and whose values the rule takes. */
function requireInputFits(entry: Entry, action: Operation, source: string, expected: Type): void {
  const property = propertyOf(source);
  const segment = segmentOf(action);
  const input = entry.inputs.get(segment);
  const schema = input?.properties.get(property);
  const isKnown = input !== undefined && schema !== undefined;
  require(isKnown, `source '${source}': the action '${segment}' takes no such input`);
  const isGiven = !isBooleanAt(schema, "readOnly") && isAlwaysGiven(input, property);
  require(isGiven, `expected a required input of the action '${segment}', got '${source}'`);
  const misfit = misfitOf(schema, expected, input.schema);
  require(misfit === undefined, `source '${source}' ${misfit}`);
}

/** Java keeps the arguments of a JsonLogic source in a TreeMap, so they read in the order of their names. */
export const sortedOf = <Item>(itemsByName: ReadonlyMap<string, Item>): ReadonlyMap<string, Item> =>
  new Map([...itemsByName].sort(([first], [second]) => (first < second ? -1 : 1)));

/** The properties of the stored item that a source reads, itself or through an argument of its calculation. */
export const storedPropertiesOf = (source: Source): readonly string[] => [
  ...(source.kind === SourceKind.stored ? [source.property] : []),
  ...[...source.arguments.values()].flatMap(storedPropertiesOf),
];

/** Whether a source reads what is stored of the item, itself or through an argument of its calculation. */
export const readsStored = (source: Source): boolean =>
  source.kind === SourceKind.stored || [...source.arguments.values()].some(readsStored);

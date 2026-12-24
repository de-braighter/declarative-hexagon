import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { type Entry, type Json, type JsonObject, membersOf } from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { type JsonLogicProvider, jsonLogicProviderOf } from "../jsonlogic/provider.ts";
import { bindingsOfInputs } from "../run.ts";
import { Kind, scalarType, type Type } from "../type.ts";
import type { Value } from "../value.ts";
import { isBooleanAt, isRequiredIn, jsonAt, kindAt, scalarAt, textAt } from "./json-values.ts";
import { satisfies } from "./satisfies.ts";

/** Where a rule input comes from, as Java's RuleBinding.Kind names it. */
export const SourceKind = {
  proposed: "proposed",
  stored: "stored",
  context: "context",
  jsonLogic: "jsonLogic",
} as const;
export type SourceKind = (typeof SourceKind)[keyof typeof SourceKind];

/** A property of the proposal or the stored item, a fixed fact of the weave file, or a JsonLogic calculation. */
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
  readonly weave: string;
}

const SOURCE = /^(proposed|stored|context)\.[^.]+$/;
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

function documentAt(weave: string, location: string): string {
  try {
    return UTF8.decode(readFileSync(resolve(dirname(weave), location)));
  } catch {
    throw new InvalidRule(`Cannot read JsonLogic document '${location}'`);
  }
}

/** The scalar type of a JsonLogic input: the type of its property, or of its fixed fact's value. */
function providerInputTypeOf(around: Surroundings, source: string): Type {
  require(SOURCE.test(source), `invalid JsonLogic input source '${source}'`);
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
  const isStored = source.startsWith("stored.");
  requireSchemaFits(around.entry, source, expected);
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
  const kind = textAt(schema, "type");
  require(isCompatible(
    expected.kind,
    kind,
  ), `incompatible source '${source}' for ${expected.kind.toUpperCase()}`);
  require(satisfies(schema, expected), `source '${source}' allows values outside the rule input contract`);
}

function isCompatible(expected: Kind, kind: string): boolean {
  if (expected === Kind.number) {
    return kind === Kind.number || kind === Kind.integer;
  }
  return expected !== Kind.array && expected !== Kind.object && kind === expected;
}

/** Java keeps the arguments of a JsonLogic source in a TreeMap, so they read in the order of their names. */
export const sortedOf = <Item>(itemsByName: ReadonlyMap<string, Item>): ReadonlyMap<string, Item> =>
  new Map([...itemsByName].sort(([first], [second]) => (first < second ? -1 : 1)));

/** Whether a source reads what is stored of the item, itself or through an argument of its calculation. */
export const readsStored = (source: Source): boolean =>
  source.kind === SourceKind.stored || [...source.arguments.values()].some(readsStored);

import {
  type Action,
  type ApplicationFile,
  type Entry,
  fileBesideOf,
  type Json,
  type JsonObject,
  membersOf,
  type Operation,
  type Others,
} from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { jsonLogicProviderOf } from "../jsonlogic/provider.ts";
import { bindingsOfInputs } from "../run.ts";
import { Kind, scalarType, type Type } from "../type.ts";
import { firstOf } from "./first.ts";
import { jsonAt, kindAt, scalarAt, textAt } from "./json-values.ts";
import { referencedOf, totalOf } from "./questions.ts";
import { type Source, SourceKind } from "./source.ts";
import { propertyOf, requireInputFits, requireSchemaFits, requireSetsFit } from "./source-fit.ts";
import { sortedOf } from "./source-reads.ts";

/** What a source is read against: the contract's entry, the weave file's context and the weave file itself. */
export interface Surroundings {
  readonly entry: Entry;
  readonly context: JsonObject;
  readonly weave: ApplicationFile;
  /** The actions that the rule stands before, or none. */
  readonly actions: readonly Operation[];
  /** The actions that may have come before, since one may have set what the rule reads. */
  readonly transitions: ReadonlyMap<string, Action>;
  readonly others: Others;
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

/** The source of one input of a rule, checked against the input's contract. */
export function sourceOf(around: Surroundings, specification: Json, expected: Type): Source {
  const asked = askedOf(around, specification, expected);
  if (asked !== undefined) {
    return asked;
  }
  if (typeof specification === "string") {
    return namedSourceOf(around, specification, expected);
  }
  if (jsonAt(specification, "first") !== undefined) {
    return firstOf(
      specification,
      expected,
      (source) => askedOf(around, source, expected, true) ?? namedSourceOf(around, source, expected, true),
    );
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

/** The source of an input that asks other items, or undefined for one of another kind. */
function askedOf(
  around: Surroundings,
  specification: Json,
  expected: Type,
  isOptional = false,
): Source | undefined {
  const itemSourceOf = (source: string, type: Type): Source =>
    namedSourceOf(around, source, type, isOptional);
  const holder = around.actions.length > 0 ? SourceKind.stored : SourceKind.proposed;
  const nameOf = (property: string): Source => itemSourceOf(`${holder}.${property}`, scalarType(Kind.string));
  const asked =
    typeof specification === "string"
      ? referencedOf(around.others, specification, expected, nameOf, isOptional)
      : totalOf(around.others, specification, expected, itemSourceOf);
  return asked === undefined
    ? undefined
    : {
        kind: SourceKind.asked,
        property: asked.description,
        asked,
        arguments: new Map(
          asked.conditions.map(({ property, comparison, source }) => [`${property} ${comparison}`, source]),
        ),
      };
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

/** @param isOptional whether something else stands in for a value that is missing */
export function namedSourceOf(
  around: Surroundings,
  source: string,
  expected: Type,
  isOptional = false,
): Source {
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
      requireInputFits(around.entry, action, source, expected, isOptional);
    }
    return { kind: SourceKind.input, property, arguments: new Map() };
  }
  const isStored = source.startsWith("stored.");
  const isThere = isStored || around.actions.length === 0;
  require(isThere, `source '${source}' does not exist before an action, which proposes no item`);
  requireSchemaFits(around.entry, source, expected, isOptional);
  if (isStored) {
    requireSetsFit(around.transitions, source, expected, isOptional);
  }
  return { kind: isStored ? SourceKind.stored : SourceKind.proposed, property, arguments: new Map() };
}

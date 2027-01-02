import {
  Comparison,
  type Entry,
  type ItemReference,
  type Json,
  type JsonObject,
  Measure,
  membersOf,
  type Others,
  type Question,
  type QuestionCondition,
  typeOf,
} from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";
import { Kind, scalarType, type Type } from "../type.ts";
import { isBooleanAt, isRequiredIn, jsonAt, textAt } from "./json-values.ts";
import { misfitOf } from "./rule-fit.ts";
import type { Source } from "./source.ts";
import type { Facts } from "./specification.ts";

/** A condition of a question, whose value a source of the rule gives. */
interface AskedCondition {
  readonly property: string;
  readonly comparison: Comparison;
  readonly source: Source;
}

/** What an input of a rule asks of other items, before the values of a call are known. */
export interface Asked {
  readonly of: string;
  readonly measure: Measure;
  readonly property?: string;
  readonly reference?: ItemReference;
  readonly conditions: readonly AskedCondition[];
  /** As the model and the archive write it. */
  readonly description: string;
}

/** Reads a source of the item, an input or the context, and checks it against the type that its place takes. */
type SourceOf = (source: string, expected: Type) => Source;

const REFERENCED = /^referenced\.([^.]+)\.([^.]+)$/;
const COMPARISONS = new Set<string>(Object.values(Comparison));
const KINDS_BY_TYPE: ReadonlyMap<string, Kind> = new Map([
  ["string", Kind.string],
  ["boolean", Kind.boolean],
  ["integer", Kind.integer],
  ["number", Kind.number],
]);

const entryOf = (others: Others, path: string): Entry => {
  const entry = others.entries.get(path);
  require(entry !== undefined, `${path} is no resource of this file with the driven adapter 'sql'`);
  return entry;
};

/**
 * The question that `referenced.material.price` asks: the price of the item that the property material names.
 *
 * @param isOptional whether something else stands in for a value that is missing
 */
export const referencedOf = (
  others: Others,
  text: string,
  expected: Type,
  named: (property: string) => Source,
  isOptional = false,
): Asked | undefined => {
  const [, reference = "", property = ""] = REFERENCED.exec(text) ?? [];
  if (reference === "") {
    return undefined;
  }
  const of = others.references.get(reference);
  require(of !== undefined, `source '${text}': '${reference}' is no reference of this resource`);
  const entry = entryOf(others, of);
  const schema = entry.properties.get(property);
  const isThere =
    schema !== undefined &&
    !isBooleanAt(schema, "writeOnly") &&
    (isOptional || (!isBooleanAt(schema, "nullable") && isRequiredIn(entry, property)));
  const what = isOptional ? "readable" : "required readable";
  require(isThere, `expected a ${what} property of ${of}, got '${text}'`);
  const misfit = misfitOf(schema, expected, entry.schema, isOptional);
  require(misfit === undefined, `source '${text}' ${misfit}`);
  return {
    of,
    measure: Measure.value,
    property,
    reference: { from: others.path, property: reference, to: of },
    conditions: [{ property: "id", comparison: Comparison.is, source: named(reference) }],
    description: text,
  };
};

/** The question of `{ sum: kilos, of: /movements, where: … }` or `{ count: /bookings, where: … }`. */
export const totalOf = (
  others: Others,
  specification: Json,
  expected: Type,
  sourceOf: SourceOf,
): Asked | undefined => {
  const counted = jsonAt(specification, Measure.count);
  const summed = jsonAt(specification, Measure.sum);
  if (typeof counted !== "string" && typeof summed !== "string") {
    return undefined;
  }
  const of = typeof counted === "string" ? counted : textAt(specification, "of");
  const entry = entryOf(others, of);
  const conditions = conditionsOf(entry, of, jsonAt(specification, "where"), sourceOf);
  const measured = typeof summed === "string" ? `sum ${summed} of ${of}` : `count ${of}`;
  const type = typeof summed === "string" ? summedTypeOf(entry, of, summed) : Kind.integer;
  const misfit = misfitOf({ type }, expected, {});
  require(misfit === undefined, `source '${measured}' ${misfit}`);
  return {
    of,
    measure: typeof summed === "string" ? Measure.sum : Measure.count,
    ...(typeof summed === "string" ? { property: summed } : {}),
    conditions,
    description:
      conditions.length === 0 ? measured : `${measured} where ${conditions.map(wordsOf).join(", ")}`,
  };
};

const wordsOf = ({ property, comparison, source }: AskedCondition): string =>
  `${property} ${comparison} ${source.kind}.${source.property}`;

const typeAt = (entry: Entry, property: string): string => typeOf(entry.properties.get(property) ?? null);

const summedTypeOf = (entry: Entry, of: string, property: string): string => {
  const type = typeAt(entry, property);
  const isNumber = type === Kind.integer || type === Kind.number;
  require(isNumber, `cannot sum '${property}' of ${of}, which is no number`);
  return type;
};

/** The conditions in the order of their properties and comparisons, as every build writes and asks them. */
const conditionsOf = (
  entry: Entry,
  of: string,
  where: Json | undefined,
  sourceOf: SourceOf,
): readonly AskedCondition[] =>
  sortedMembersOf(where).flatMap(([property, wanted]) => {
    const kind = KINDS_BY_TYPE.get(typeAt(entry, property));
    require(kind !== undefined, `where: '${property}' is no text, number or truth value of ${of}`);
    const compared: readonly (readonly [string, Json])[] =
      typeof wanted === "string" ? [[Comparison.is, wanted]] : sortedMembersOf(wanted);
    return compared.map(([comparison, source]) => {
      require(isComparison(comparison), `where: unknown comparison '${comparison}'`);
      const isOrdered = kind !== Kind.boolean || comparison === Comparison.is;
      require(isOrdered, `where: '${property}' is a truth value, which has no order`);
      return { property, comparison, source: sourceOf(String(source), scalarType(kind)) };
    });
  });

const isComparison = (text: string): text is Comparison => COMPARISONS.has(text);

const sortedMembersOf = (value: Json | undefined): readonly (readonly [string, Json])[] =>
  [...membersOf(value)].sort(([first], [second]) => (first < second ? -1 : 1));

/** The question with the values of one call. The item of the call itself never counts. */
export const questionOf = (asked: Asked, path: string, given: Facts, context: JsonObject): Question => {
  const id = jsonAt(given.proposed, "id") ?? jsonAt(given.stored, "id");
  const { of, measure, property, reference } = asked;
  const isOwn = of === path && measure !== Measure.value && typeof id === "string";
  return {
    of,
    measure,
    ...(property === undefined ? {} : { property }),
    ...(reference === undefined ? {} : { reference }),
    conditions: asked.conditions.map((condition) => conditionOf(condition, given, context)),
    ...(isOwn ? { except: id } : {}),
  };
};

const conditionOf = (
  { property, comparison, source }: AskedCondition,
  given: Facts,
  context: JsonObject,
): QuestionCondition => {
  const holders = { proposed: given.proposed, stored: given.stored, input: given.input, context };
  const holder = source.kind in holders ? holders[source.kind as keyof typeof holders] : undefined;
  // The start has checked that the source is an object of the call, or the context.
  return { property, comparison, holder: (holder ?? {}) as JsonObject, key: source.property };
};

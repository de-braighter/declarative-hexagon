import { elementsOf, type Json } from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";
import { bindingsOfInputs } from "../run.ts";
import type { Type } from "../type.ts";
import { descriptionOf } from "./descriptions.ts";
import { jsonAt, scalarAt, textAt, textOfJson } from "./json-values.ts";
import type { Asked } from "./questions.ts";
import { type Source, SourceKind } from "./source.ts";
import type { Facts } from "./specification.ts";

const ELSE = "else";

/**
 * The first of several sources that has a value, as Java's Source.first. Each of them may lack one, since a fixed
 * value stands in at the end.
 */
export function firstOf(specification: Json, expected: Type, read: (source: string) => Source): Source {
  const sources = elementsOf(jsonAt(specification, "first")).map((source) => read(textOfJson(source)));
  const asking = sources.filter(({ asked }) => asked !== undefined);
  require(asking.length <= 1, "first: only one source may ask another item");
  const value = scalarAt(specification, ELSE);
  bindingsOfInputs(new Map([[ELSE, expected]]), new Map([[ELSE, value]]));
  const described = sources.map(descriptionOf).join(", ");
  return {
    kind: SourceKind.first,
    property: `first(${described}) else ${textAt(specification, ELSE)}`,
    value,
    arguments: new Map(sources.map((source, index) => [String(index + 1), source])),
  };
}

/** Whether a source of the item, of the input or of another item has a value in this call. */
export function isThere({ kind, property }: Source, given: Facts, argument: string): boolean {
  const holders: Partial<Record<SourceKind, Json | undefined>> = {
    [SourceKind.proposed]: given.proposed,
    [SourceKind.stored]: given.stored,
    [SourceKind.input]: given.input,
    [SourceKind.asked]: given.others,
  };
  return (jsonAt(holders[kind], kind === SourceKind.asked ? argument : property) ?? null) !== null;
}

/** What a source may ask of other items. The first of several asks at most one. */
export const askedBy = (source: Source): Asked | undefined =>
  source.kind === SourceKind.first
    ? [...source.arguments.values()].find(({ asked }) => asked !== undefined)?.asked
    : source.asked;

/** What a source asks in this call. The first of several asks nothing once it has a value, or without a reference. */
export function askedNowBy(source: Source, given: Facts): Asked | undefined {
  if (source.kind !== SourceKind.first) {
    return source.asked;
  }
  for (const one of source.arguments.values()) {
    if (one.asked !== undefined) {
      return [...one.arguments.values()].every((named) => isThere(named, given, "")) ? one.asked : undefined;
    }
    if (isThere(one, given, "")) {
      return undefined;
    }
  }
  return undefined;
}

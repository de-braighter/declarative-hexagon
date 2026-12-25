import { type JsonObject, type Operation, objectOfMembers } from "@de-braighter/hexagon-core";
import type { Offer } from "@de-braighter/hexagon-rest";
import { type Named, namesOf } from "./tool-names.ts";
import { inputSchemaOf } from "./tool-schema.ts";
import { annotationsOf, descriptionOf } from "./tool-words.ts";

/** One operation of the application, as an agent finds it; everything comes from the contract and the weave file. */
export interface Tool {
  readonly name: string;
  readonly offer: Offer;
  /** What the list of tools says about it. */
  readonly shown: JsonObject;
}

/** The tools of the offers by name, in the order of the application, as Java's Tools.of makes them. */
export const toolsOf = (offers: readonly Offer[]): ReadonlyMap<string, Tool> => {
  const togetherByPath = new Map<string, Operation[]>();
  for (const offer of offers) {
    togetherByPath.set(offer.path, [...(togetherByPath.get(offer.path) ?? []), offer.operation]);
  }
  const toolOf = ({ name, offer }: Named): readonly [string, Tool] => [
    name,
    { name, offer, shown: shownOf(name, offer, togetherByPath.get(offer.path) ?? []) },
  ];
  return new Map(namesOf(offers).map(toolOf));
};

const shownOf = (name: string, offer: Offer, together: readonly Operation[]): JsonObject =>
  objectOfMembers([
    ["name", name],
    ["description", descriptionOf(offer, together)],
    ["inputSchema", inputSchemaOf(offer)],
    ["annotations", annotationsOf(offer.operation)],
  ]);

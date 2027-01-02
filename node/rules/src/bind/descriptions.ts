import type { BoundRule } from "./binding-of.ts";
import { type Source, SourceKind } from "./source.ts";
import { sortedOf } from "./source-reads.ts";

/** A source as Java's RuleBinding.Source.description writes it, which the archive records with each decision. */
export function descriptionOf(source: Source): string {
  if (source.asked !== undefined) {
    return source.asked.description;
  }
  if (source.kind === SourceKind.first) {
    return source.property;
  }
  if (source.kind !== SourceKind.jsonLogic) {
    return `${source.kind}.${source.property}`;
  }
  return `jsonLogic:${source.provider?.document ?? ""} inputs:${mapTextOf(descriptionsOf(source.arguments))}`;
}

const descriptionsOf = (sources: ReadonlyMap<string, Source>): ReadonlyMap<string, string> =>
  sortedOf(new Map([...sources].map(([name, source]) => [name, descriptionOf(source)])));

/** A map as Java's Map.toString writes it, such as `{a=proposed.x, b=stored.y}`. */
const mapTextOf = (textsByName: ReadonlyMap<string, string>): string =>
  `{${[...textsByName].map(([name, text]) => `${name}=${text}`).join(", ")}}`;

export const inputDescriptionsOf = (binding: BoundRule): ReadonlyMap<string, string> =>
  descriptionsOf(binding.sources);

export const outputPathsOf = (binding: BoundRule): ReadonlyMap<string, string> =>
  sortedOf(new Map([...binding.outputs].map(([property, output]) => [property, output.path])));

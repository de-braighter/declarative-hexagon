import type { JsonObject, RuleBinding } from "@de-braighter/hexagon-core";
import type { BoundRule } from "./binding-of.ts";
import { inputDescriptionsOf, outputPathsOf } from "./descriptions.ts";
import { outputValuesOf, proposedPropertiesOf } from "./judge.ts";
import { type Asked, questionOf } from "./questions.ts";
import { readsStored } from "./source-reads.ts";

/** What the inputs of a binding ask of other items, by their name. */
export const askedOf = (binding: BoundRule): ReadonlyMap<string, Asked> =>
  new Map(
    [...binding.sources].flatMap(([argument, { asked }]) => (asked === undefined ? [] : [[argument, asked]])),
  );

export const usesStored = (binding: BoundRule): boolean => [...binding.sources.values()].some(readsStored);

/** What the core keeps of a binding. */
export const ruleBindingOf = (binding: BoundRule, path: string, context: JsonObject): RuleBinding => ({
  name: binding.name,
  outputs: new Set(binding.outputs.keys()),
  usesStored: usesStored(binding),
  inputs: inputDescriptionsOf(binding),
  allow: binding.allow,
  paths: outputPathsOf(binding),
  ...(binding.refusal === undefined ? {} : { refusal: binding.refusal }),
  isArchived: binding.archive !== undefined,
  proposedProperties: proposedPropertiesOf(binding),
  asks: new Set([...askedOf(binding).values()].map(({ of }) => of)),
  questionsOf: (facts) =>
    new Map(
      [...askedOf(binding)].map(([argument, asked]) => [argument, questionOf(asked, path, facts, context)]),
    ),
  valuesOf: outputValuesOf(binding),
});

import type { JsonObject, RuleBinding } from "@de-braighter/hexagon-core";
import type { BoundRule } from "./binding-of.ts";
import { inputDescriptionsOf, outputPathsOf } from "./descriptions.ts";
import { askedBy, askedNowBy } from "./first.ts";
import { outputValuesOf, proposedPropertiesOf } from "./judge.ts";
import { type Asked, questionOf } from "./questions.ts";
import { readsStored } from "./source-reads.ts";
import type { Facts } from "./specification.ts";

/** What the inputs of a binding ask of other items, by their name: in a call with these facts, or at all. */
export const askedOf = (binding: BoundRule, facts?: Facts): ReadonlyMap<string, Asked> =>
  new Map(
    [...binding.sources].flatMap(([argument, source]) => {
      const asked = facts === undefined ? askedBy(source) : askedNowBy(source, facts);
      return asked === undefined ? [] : [[argument, asked]];
    }),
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
      [...askedOf(binding, facts)].map(([argument, asked]) => [
        argument,
        questionOf(asked, path, facts, context),
      ]),
    ),
  valuesOf: outputValuesOf(binding),
});

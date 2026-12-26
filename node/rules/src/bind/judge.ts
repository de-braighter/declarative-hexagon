import { type JsonObject, type RuleFacts, RuleRejection } from "@de-braighter/hexagon-core";
import type { BoundRule } from "./binding-of.ts";
import { outputsOf, Rejection } from "./evaluation.ts";
import { jsonOfOutputs } from "./output-values.ts";
import { type Source, SourceKind } from "./sources.ts";

/**
 * Runs a bound rule on the facts and answers the values of its outputs, or ends with a RuleRejection when it says no, as Java's RuleBinding.apply ends
 * with a Problem of status 422 that names its properties.
 */
export const outputValuesOf =
  (binding: BoundRule) =>
  (facts: RuleFacts): JsonObject => {
    try {
      return jsonOfOutputs(binding.outputs, outputsOf(binding, facts));
    } catch (failure) {
      if (failure instanceof Rejection) {
        throw new RuleRejection(failure.message, rejectionPropertiesOf(binding));
      }
      throw failure;
    }
  };

/**
 * What a rejection is about, as Java's RuleBinding.rejected names it: the property of the refusal, or, if
 * nobody has said it, every value that comes from the caller, in the order of their names.
 */
const rejectionPropertiesOf = (binding: BoundRule): readonly string[] => {
  if (binding.refusal !== undefined) {
    return binding.refusal.property === undefined ? [] : [binding.refusal.property];
  }
  const sources = [...binding.sources.values()];
  const properties = new Set([
    ...sources.flatMap(propertiesOf(SourceKind.proposed)),
    ...sources.flatMap(propertiesOf(SourceKind.input)),
  ]);
  return [...properties].sort((first, second) => (first < second ? -1 : 1));
};

/** The properties of the proposal that a rule reads, also through an argument of a calculation. */
export const proposedPropertiesOf = (binding: BoundRule): ReadonlySet<string> =>
  new Set([...binding.sources.values()].flatMap(propertiesOf(SourceKind.proposed)));

/** The properties of one kind that a source reads, itself or through an argument of its calculation. */
const propertiesOf =
  (kind: SourceKind) =>
  (source: Source): readonly string[] => [
    ...(source.kind === kind ? [source.property] : []),
    ...[...source.arguments.values()].flatMap(propertiesOf(kind)),
  ];

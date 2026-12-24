import type { Json } from "@de-braighter/hexagon-core";
import { identifierOf, withEvidence } from "../archive.ts";
import { runComposition } from "../compositions.ts";
import { InvalidRule } from "../invalid.ts";
import { runJsonLogic } from "../jsonlogic/provider.ts";
import { run } from "../run.ts";
import { booleanOf, type Value } from "../value.ts";
import { runVersioned } from "../versioned-plan.ts";
import type { BoundRule } from "./binding-of.ts";
import { inputDescriptionsOf, outputPathsOf } from "./descriptions.ts";
import { jsonAt, scalarOf } from "./json-values.ts";
import { convertedOf, selectedOf } from "./outputs.ts";
import { type Source, SourceKind } from "./sources.ts";

/** The rule said no: the proposal is rejected, as Java's Problem of status 422 says. */
export class Rejection extends Error {}

/** The rule could not be evaluated on the proposal, as Java's IllegalStateException of a binding says. */
export class EvaluationFailure extends Error {}

function factOf(source: Source, proposal: Json, stored: Json | undefined): Value {
  switch (source.kind) {
    case SourceKind.proposed:
      return scalarOf(jsonAt(proposal, source.property));
    case SourceKind.stored:
      return scalarOf(jsonAt(stored, source.property));
    case SourceKind.context:
      return source.value ?? null;
    default: {
      const facts = factsOf(source.arguments, proposal, stored);
      // A source of kind jsonLogic always holds its provider.
      return source.provider === undefined ? null : runJsonLogic(source.provider, facts);
    }
  }
}

const factsOf = (
  sources: ReadonlyMap<string, Source>,
  proposal: Json,
  stored: Json | undefined,
): Map<string, Value> =>
  new Map([...sources].map(([argument, source]) => [argument, factOf(source, proposal, stored)]));

function resultOf(binding: BoundRule, facts: ReadonlyMap<string, Value>): Value {
  if (binding.versioned !== undefined) {
    return runVersioned(binding.versioned, facts);
  }
  if (binding.composition !== undefined) {
    return runComposition(binding.composition, facts);
  }
  // A bound rule runs exactly one of a versioned decision, a composition and a rule.
  return binding.plan === undefined ? null : run(binding.plan, facts);
}

/** The result with its evidence, which an example identifies without writing, as Java's DecisionArchive.identify. */
function identifiedOf(binding: BoundRule, facts: ReadonlyMap<string, Value>, result: Value): Value {
  if (binding.archive === undefined || binding.versioned === undefined || binding.documents === undefined) {
    return result;
  }
  const evidence = identifierOf({
    release: binding.versioned.release,
    documents: binding.documents,
    selector: binding.name,
    facts,
    result,
    inputs: inputDescriptionsOf(binding),
    allow: binding.allow,
    store: outputPathsOf(binding),
  });
  return withEvidence(result, evidence);
}

/** The outputs of a binding for a proposal; a false verdict rejects it, and a failure of the rule stops it. */
export function outputsOf(binding: BoundRule, proposal: Json, stored: Json | undefined): Map<string, Value> {
  try {
    const facts = factsOf(binding.sources, proposal, stored);
    const result = identifiedOf(binding, facts, resultOf(binding, facts));
    if (binding.allow !== null && !booleanOf(selectedOf(result, binding.allow))) {
      throw new Rejection(`Rule '${binding.name}' rejected the proposal`);
    }
    return new Map([...binding.outputs].map(([property, output]) => [property, convertedOf(output, result)]));
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new EvaluationFailure(`Rule '${binding.name}' could not be evaluated`);
    }
    throw failure;
  }
}

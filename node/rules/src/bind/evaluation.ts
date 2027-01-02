import { identifierOf, withEvidence } from "../archive.ts";
import { runComposition } from "../compositions.ts";
import { InvalidRule } from "../invalid.ts";
import { runJsonLogic } from "../jsonlogic/provider.ts";
import { run } from "../run.ts";
import { booleanOf, type Value } from "../value.ts";
import { runVersioned } from "../versioned-plan.ts";
import type { BoundRule } from "./binding-of.ts";
import { inputDescriptionsOf, outputPathsOf } from "./descriptions.ts";
import { isThere } from "./first.ts";
import { factAt } from "./json-values.ts";
import { convertedOf, selectedOf } from "./outputs.ts";
import { type Source, SourceKind } from "./source.ts";
import type { Facts } from "./specification.ts";

/** The rule said no: the proposal is rejected, as Java's Problem of status 422 says. */
export class Rejection extends Error {}

/** The rule could not be evaluated on the proposal, as Java's IllegalStateException of a binding says. */
export class EvaluationFailure extends Error {}

function factOf(argument: string, source: Source, given: Facts): Value {
  switch (source.kind) {
    case SourceKind.proposed:
      return factAt(given.proposed, source.property);
    case SourceKind.stored:
      return factAt(given.stored, source.property);
    case SourceKind.input:
      return factAt(given.input, source.property);
    case SourceKind.asked:
      return factAt(given.others, argument);
    case SourceKind.context:
      return source.value ?? null;
    case SourceKind.first: {
      const found = [...source.arguments.values()].find((one) => isThere(one, given, argument));
      return found === undefined ? (source.value ?? null) : factOf(argument, found, given);
    }
    default: {
      const facts = factsOf(source.arguments, given);
      // A source of kind jsonLogic always holds its provider.
      return source.provider === undefined ? null : runJsonLogic(source.provider, facts);
    }
  }
}

const factsOf = (sources: ReadonlyMap<string, Source>, given: Facts): Map<string, Value> =>
  new Map([...sources].map(([argument, source]) => [argument, factOf(argument, source, given)]));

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

/** The outputs of a binding for what is given; a false verdict rejects it, and a failure of the rule stops it. */
export function outputsOf(binding: BoundRule, given: Facts): Map<string, Value> {
  try {
    const facts = factsOf(binding.sources, given);
    const result = identifiedOf(binding, facts, resultOf(binding, facts));
    if (binding.allow !== null && !booleanOf(selectedOf(result, binding.allow))) {
      throw new Rejection(binding.refusal?.message ?? `Rule '${binding.name}' rejected the proposal`);
    }
    return new Map([...binding.outputs].map(([property, output]) => [property, convertedOf(output, result)]));
  } catch (failure) {
    if (failure instanceof InvalidRule) {
      throw new EvaluationFailure(`Rule '${binding.name}' could not be evaluated`);
    }
    throw failure;
  }
}

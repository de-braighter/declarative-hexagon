import { membersOf } from "@de-braighter/hexagon-core";
import { InvalidRule, require } from "../invalid.ts";
import { Rational } from "../rational.ts";
import type { Value } from "../value.ts";
import type { BoundRule } from "./binding-of.ts";
import { EvaluationFailure, outputsOf, Rejection } from "./evaluation.ts";
import { scalarAt } from "./json-values.ts";
import type { Example } from "./specification.ts";

const areEqualScalars = (first: Value, second: Value): boolean =>
  first instanceof Rational && second instanceof Rational ? first.equals(second) : first === second;

/** Whether two sets of names hold the same names, as Java compares the key sets of two objects. */
const areSameNames = (first: Iterable<string>, second: Iterable<string>): boolean => {
  const names = new Set(first);
  const others = new Set(second);
  return names.size === others.size && [...names].every((name) => others.has(name));
};

function checkApproved(binding: BoundRule, example: Example, actual: ReadonlyMap<string, Value>): void {
  require(example.allowed, "expected a rejected proposal");
  const isMapped = areSameNames(
    actual.keys(),
    membersOf(example.outputs).map(([name]) => name),
  );
  require(isMapped, `expected the mapped output fields [${[...binding.outputs.keys()].join(", ")}]`);
  for (const [name, _expected] of membersOf(example.outputs)) {
    const isExpected = areEqualScalars(actual.get(name) ?? null, scalarAt(example.outputs, name));
    require(isExpected, `unexpected example output '${name}'`);
  }
}

/** Runs one example as Java's RuleBinding.check does, without recording a decision. */
function checkExample(binding: BoundRule, example: Example): void {
  let actual: ReadonlyMap<string, Value>;
  try {
    actual = outputsOf(binding, example.facts);
  } catch (failure) {
    if (failure instanceof Rejection) {
      const isExpected = !example.allowed && Object.keys(example.outputs).length === 0;
      require(isExpected, "expected an approved proposal with its outputs");
      return;
    }
    if (failure instanceof EvaluationFailure) {
      throw new InvalidRule("binding example could not be evaluated");
    }
    throw failure;
  }
  checkApproved(binding, example, actual);
}

/** An example must say what the rule stands before: a proposal of an item, or the input of an action. */
function checkGiven({ facts }: Example, isBeforeAction: boolean): void {
  if (isBeforeAction) {
    require(facts.input !== undefined, "expected 'input', as an action proposes no item");
  } else {
    require(facts.proposed !== undefined, "expected 'proposed'");
  }
}

/** Runs every example of a binding; a failed one is named by its number, from 1. */
export function checkExamples(
  binding: BoundRule,
  examples: readonly Example[],
  isBeforeAction: boolean,
): void {
  for (const [index, example] of examples.entries()) {
    try {
      checkGiven(example, isBeforeAction);
      checkExample(binding, example);
    } catch (failure) {
      throw failure instanceof InvalidRule
        ? new InvalidRule(`example ${index + 1}: ${failure.message}`)
        : failure;
    }
  }
}

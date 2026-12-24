/**
 * An explicitly configured JsonLogic formula, as Java's `JsonLogicProvider` runs it: the document is checked at
 * construction, the facts cross the exact boundary in, and the library's double crosses it out (JSONLOGIC.md).
 */
import { InvalidRule, require } from "../invalid.ts";
import { Rational } from "../rational.ts";
import { bindingsOfInputs } from "../run.ts";
import { isScalar, type Type, validate } from "../type.ts";
import type { Value } from "../value.ts";
import { arithmeticOperations } from "./arithmetic-operations.ts";
import { documentOf } from "./document-reader.ts";
import { type Evaluate, evaluatorOf, type Operation } from "./evaluation.ts";
import { javaDoubleTextOf, type LogicMap, type LogicValue } from "./java-values.ts";
import { listOperations } from "./list-operations.ts";
import type { LogicNode, Operator } from "./logic-node.ts";
import { logicOperations } from "./logic-operations.ts";
import { doubleOfFact, isSafeResult } from "./safe-numbers.ts";
import { textOperations } from "./text-operations.ts";

const OPERATIONS: ReadonlyMap<Operator, Operation> = new Map([
  ...arithmeticOperations,
  ...logicOperations,
  ...listOperations,
  ...textOperations,
]);
const EVALUATE: Evaluate = evaluatorOf(OPERATIONS);

export interface JsonLogicProvider {
  readonly document: string;
  readonly inputs: ReadonlyMap<string, Type>;
  readonly returns: Type;
  readonly tree: LogicNode;
}

/** A provider of a document, refused with `InvalidRule` where Java's constructor refuses it. */
export function jsonLogicProviderOf(
  document: string,
  inputs: ReadonlyMap<string, Type>,
  returns: Type,
): JsonLogicProvider {
  for (const type of [...inputs.values(), returns]) {
    require(isScalar(type), "JsonLogic provider requires scalar contracts");
  }
  return { document, inputs, returns, tree: documentOf(document) };
}

function inputValueOf(fact: Value): LogicValue {
  if (!(fact instanceof Rational)) {
    // A scalar type admits no list or record, so a fact here is a text, a Boolean or null.
    return fact as LogicValue;
  }
  const value = doubleOfFact(fact.numerator, fact.denominator);
  require(value !== undefined, "JsonLogic number is outside its safe decimal boundary");
  return value;
}

/** The library's answer; every failure of the library is one refusal (JSONLOGIC.md Q4). */
function evaluatedOf(tree: LogicNode, data: LogicMap): LogicValue {
  try {
    return EVALUATE(tree, data);
  } catch (failure) {
    throw new InvalidRule(`JsonLogic evaluation failed: ${String(failure)}`);
  }
}

function resultOf(value: LogicValue): Value {
  if (typeof value === "number") {
    require(Number.isFinite(value), "JsonLogic result must be finite");
    require(isSafeResult(value), "JsonLogic number is outside its safe decimal boundary");
    return Rational.parse(javaDoubleTextOf(value));
  }
  require(value === null || typeof value !== "object", "JsonLogic result must be a scalar");
  return value;
}

/** Runs the provider on its facts; an evaluation failure is an error, and no other rule is selected for it. */
export function runJsonLogic(provider: JsonLogicProvider, facts: ReadonlyMap<string, Value>): Value {
  const data: LogicMap = new Map();
  for (const [name, fact] of bindingsOfInputs(provider.inputs, facts)) {
    data.set(name, inputValueOf(fact));
  }
  const result = resultOf(evaluatedOf(provider.tree, data));
  validate(provider.returns, result);
  return result;
}

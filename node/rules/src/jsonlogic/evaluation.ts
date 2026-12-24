/**
 * Evaluates a document as json-logic-java 1.1.0's `JsonLogicEvaluator` does, a deliberate copy of its behaviour.
 * Where the library throws, of its own exceptions or of Java's, the evaluation throws `LibraryFailure`; the
 * provider refuses every failure alike (JSONLOGIC.md Q4).
 */
import { javaIntegerOf, javaIntOf } from "./java-numbers.ts";
import { isLogicList, isLogicMap, type LogicValue, markArrayLike } from "./java-values.ts";
import { type LogicNode, NodeKind, type Operator } from "./logic-node.ts";

/** A failure of the library during a run, such as `JsonLogicEvaluationException` or `NullPointerException`. */
export class LibraryFailure extends Error {}

export type Evaluate = (node: LogicNode, data: LogicValue) => LogicValue;
/** An operator that reads its argument nodes itself, such as `if`, which evaluates one branch only. */
export type Operation = (evaluate: Evaluate, parts: readonly LogicNode[], data: LogicValue) => LogicValue;

export function fail(message: string): never {
  throw new LibraryFailure(message);
}

/** The evaluator over a table of operations, which the provider builds once. */
export function evaluatorOf(operations: ReadonlyMap<Operator, Operation>): Evaluate {
  const evaluate: Evaluate = (node, data) => {
    switch (node.kind) {
      case NodeKind.literal:
        return node.value;
      case NodeKind.array:
        return node.items.map((item) => evaluate(item, data));
      case NodeKind.variable:
        return variableOf(evaluate, node.key, node.fallback, data);
      default:
        return (operations.get(node.operator) ?? fail(`Undefined operation '${node.operator}'`))(
          evaluate,
          node.arguments,
          data,
        );
    }
  };
  return evaluate;
}

/** The library's `var`: its fallback is evaluated first, on no data, so a failure there always counts. */
function variableOf(
  evaluate: Evaluate,
  keyNode: LogicNode,
  fallbackNode: LogicNode,
  data: LogicValue,
): LogicValue {
  const fallback = evaluate(fallbackNode, null);
  if (data === null) {
    return fallback;
  }
  const key = evaluate(keyNode, data);
  if (key === null) {
    return data;
  }
  if (typeof key === "number") {
    const index = javaIntOf(key);
    return isLogicList(data) && index >= 0 && index < data.length ? (data[index] ?? null) : fallback;
  }
  if (typeof key !== "string") {
    return fail("var first argument must be null, number, or string");
  }
  return key === "" ? data : pathValueOf(key, data, fallback);
}

function pathValueOf(path: string, data: LogicValue, fallback: LogicValue): LogicValue {
  let value = data;
  for (const part of javaSplitOf(path)) {
    value = partValueOf(part, value);
    if (value === null) {
      return fallback;
    }
  }
  return value;
}

function partValueOf(part: string, data: LogicValue): LogicValue {
  if (isLogicList(data)) {
    const index = javaIntegerOf(part) ?? fail(`For input string: "${part}"`);
    return index >= 0 && index < data.length ? (data[index] ?? null) : null;
  }
  return isLogicMap(data) ? (data.get(part) ?? null) : null;
}

/** Java's `path.split("\\.")`: the parts between dots, with empty parts at the end dropped. */
function javaSplitOf(path: string): string[] {
  const parts = path.split(".");
  while (parts.length > 0 && parts[parts.length - 1] === "") {
    parts.pop();
  }
  return parts;
}

/**
 * The library's `PreEvaluatedArgumentsExpression`: the arguments' values, or the items of the one argument when
 * it is the only one and a list.
 */
export function valuesOf(
  evaluate: Evaluate,
  parts: readonly LogicNode[],
  data: LogicValue,
): readonly LogicValue[] {
  const values = parts.map((part) => evaluate(part, data));
  const [only] = values;
  return values.length === 1 && only !== undefined && isLogicList(only) ? markArrayLike([...only]) : values;
}

/** An operation of values alone, as the library's pre-evaluated expressions are. */
export const ofValues =
  (operation: (values: readonly LogicValue[], data: LogicValue) => LogicValue): Operation =>
  (evaluate, parts, data) =>
    operation(valuesOf(evaluate, parts, data), data);

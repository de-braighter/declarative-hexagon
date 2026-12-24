/** The library's `map`, `filter`, `reduce`, `all`, `some`, `none`, `merge` and `in`. */
import { type Evaluate, fail, type Operation, ofValues } from "./evaluation.ts";
import {
  isJavaEqual,
  isLogicList,
  isTruthy,
  javaTextOf,
  type LogicMap,
  type LogicValue,
} from "./java-values.ts";
import { type LogicNode, Operator } from "./logic-node.ts";

/** The list and the node that each item runs, from the two arguments of an operator over a list. */
function listAndBodyOf(
  evaluate: Evaluate,
  parts: readonly LogicNode[],
  data: LogicValue,
): readonly [LogicValue, LogicNode] {
  const [listNode, body] = parts;
  if (listNode === undefined || body === undefined) {
    return fail("expects exactly 2 arguments");
  }
  return [evaluate(listNode, data), body];
}

const mapOf: Operation = (evaluate, parts, data) => {
  const [list, body] = listAndBodyOf(evaluate, parts, data);
  return isLogicList(list) ? list.map((item) => evaluate(body, item)) : [];
};

const filterOf: Operation = (evaluate, parts, data) => {
  const [list, body] = listAndBodyOf(evaluate, parts, data);
  if (!isLogicList(list)) {
    return fail("first argument to filter must be a valid array");
  }
  return list.filter((item) => isTruthy(evaluate(body, item)));
};

/** `reduce` runs its body on one mapping `{current, accumulator}`, in that order, which each step changes. */
const reduceOf: Operation = (evaluate, parts, data) => {
  const [listNode, body, initial] = parts;
  if (listNode === undefined || body === undefined || initial === undefined) {
    return fail("reduce expects exactly 3 arguments");
  }
  const list = evaluate(listNode, data);
  const accumulator = evaluate(initial, data);
  if (!isLogicList(list)) {
    return accumulator;
  }
  // Java's HashMap of the two names iterates `current` first, whichever was put first.
  let context: LogicMap | undefined;
  for (const item of list) {
    if (context === undefined) {
      context = new Map([
        ["current", item],
        ["accumulator", accumulator],
      ]);
    }
    context.set("current", item);
    context.set("accumulator", evaluate(body, context));
  }
  return context === undefined ? accumulator : (context.get("accumulator") ?? null);
};

const allOf: Operation = (evaluate, parts, data) => {
  const [list, body] = listAndBodyOf(evaluate, parts, data);
  if (list === null) {
    return false;
  }
  if (!isLogicList(list)) {
    return fail("first argument to all must be a valid array");
  }
  return list.length > 0 && list.every((item) => isTruthy(evaluate(body, item)));
};

function existenceOf(isSome: boolean): Operation {
  return (evaluate, parts, data) => {
    const [list, body] = listAndBodyOf(evaluate, parts, data);
    if (list === null) {
      return !isSome;
    }
    if (!isLogicList(list)) {
      return fail(`first argument must be a valid array`);
    }
    return list.some((item) => isTruthy(evaluate(body, item))) === isSome;
  };
}

const mergeOf = (values: readonly LogicValue[]): LogicValue =>
  values.flatMap((value) => (isLogicList(value) ? value : [value]));

/** `in`: a text holds another's Java text, and a list holds an item equal by Java's `equals`. */
function holdsOf(values: readonly LogicValue[]): boolean {
  const [needle = null, haystack = null] = values;
  if (values.length < 2) {
    return false;
  }
  if (typeof haystack === "string") {
    const text = javaTextOf(needle);
    return text !== undefined && haystack.includes(text);
  }
  return isLogicList(haystack) && haystack.some((item) => isJavaEqual(needle, item));
}

export const listOperations: ReadonlyMap<Operator, Operation> = new Map([
  [Operator.map, mapOf],
  [Operator.filter, filterOf],
  [Operator.reduce, reduceOf],
  [Operator.all, allOf],
  [Operator.some, existenceOf(true)],
  [Operator.none, existenceOf(false)],
  [Operator.merge, ofValues(mergeOf)],
  [Operator.in, ofValues(holdsOf)],
]);

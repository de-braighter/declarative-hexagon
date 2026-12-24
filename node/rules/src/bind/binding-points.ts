import { hookPointOf, Layer, type Operation, Operations } from "@de-braighter/hexagon-core";
import { require } from "../invalid.ts";

const SUPPORTED =
  "only usecase.beforeCreate, usecase.beforeUpdate and usecase.before with an action are supported";
const SEVERAL_INPUTS =
  "They have different inputs, so each needs a binding of its own, which may name the same rule";

/** The actions that a binding stands before. One that stands before an action stands before nothing else. */
export function actionsBefore(hooks: ReadonlyMap<string, string>, name: string): readonly Operation[] {
  const operations = pointsOf(hooks, name).map((point) => operationBefore(point, name));
  const actions = operations.filter((operation) => operation.isAction);
  const isEitherOr = actions.length === 0 || actions.length === operations.length;
  require(isEitherOr, `rule binding '${name}' stands before an action and before another write. ${SEVERAL_INPUTS}`);
  return actions;
}

/** The points of a resource whose hook has this name. */
export const pointsOf = (hooks: ReadonlyMap<string, string>, name: string): readonly string[] =>
  [...hooks].filter(([, hook]) => hook === name).map(([point]) => point);

function operationBefore(key: string, name: string): Operation {
  const point = hookPointOf(key);
  const isSupported = point?.layer === Layer.usecase && point.isBefore && isWrite(point.operation);
  require(isSupported, `rule binding '${name}' does not fit ${key}: ${SUPPORTED}`);
  return point.operation;
}

const isWrite = (operation: Operation): boolean =>
  operation.isAction || [Operations.create.name, Operations.update.name].includes(operation.name);

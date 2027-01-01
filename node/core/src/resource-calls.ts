import { type Access, EVERYBODY } from "./access.ts";
import { compareOperations, isTogether, type Operation, segmentOf } from "./operation.ts";
import type { Resource } from "./resource.ts";
import type { Together } from "./together.ts";

/** The actions that one call does with several items. */
export const togethersOf = (resource: Resource): readonly Together[] =>
  [...resource.actions.values()].flatMap(({ together }) => (together === undefined ? [] : [together]));

/** Every call on the resource: its operations, then its actions with several items. */
export const callsOfResource = (resource: Resource): readonly Operation[] => [
  ...resource.operations.values(),
  ...togethersOf(resource)
    .map(({ operation }) => operation)
    .sort(compareOperations),
];

/** Who may make a call on the resource. What the contract does not restrict is open. */
export const accessOfCall = (resource: Resource, operation: Operation): Access => {
  const access = isTogether(operation)
    ? resource.actions.get(segmentOf(operation))?.together?.access
    : resource.accesses.get(operation.name);
  return access ?? EVERYBODY;
};

/** The calls that are not for everybody, so somebody has to know the persons. */
export const closedOperationsOf = (resource: Resource): readonly Operation[] =>
  callsOfResource(resource).filter((operation) => !accessOfCall(resource, operation).isOpen);

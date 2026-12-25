import { type Access, EVERYBODY, type Operation } from "@de-braighter/hexagon-core";
import { HttpStatus, type Person, Problem } from "@de-braighter/hexagon-flow";
import type { Route } from "./route.ts";

export const accessOf = (route: Route, operation: Operation): Access =>
  route.served.resource.accesses.get(operation.name) ?? EVERYBODY;

/** Whether the person may call: everybody may an open operation, a person with all roles of one alternative the rest. */
export const isAllowed = (access: Access, person: Person | undefined): boolean =>
  access.isOpen ||
  (person !== undefined && access.alternatives.some((roles) => roles.every((role) => person.has(role))));

export const allow = (access: Access, person: Person | undefined): void => {
  if (isAllowed(access, person)) {
    return;
  }
  if (person === undefined) {
    throw new Problem(HttpStatus.unauthorized, "Sign in first");
  }
  throw new Problem(HttpStatus.forbidden, `This needs a role that ${person.name} does not have`);
};

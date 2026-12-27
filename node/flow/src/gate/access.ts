import { EVERYBODY } from "@de-braighter/hexagon-core";
import type { Person } from "../person.ts";
import { Problem } from "../problem.ts";
import { HttpStatus } from "../status.ts";
import type { Offer } from "./gate.ts";

/** Whether anybody may make the call, also without a sign-in. */
export const isOpen = (offer: Offer): boolean => accessOf(offer).isOpen;

/** Whether the person may call: everybody may an open operation, a person with all roles of one alternative the rest. */
export const mayCall = (offer: Offer, person: Person | undefined): boolean =>
  isOpen(offer) ||
  (person !== undefined &&
    accessOf(offer).alternatives.some((roles) => roles.every((role) => person.has(role))));

export const checkMayCall = (offer: Offer, person: Person | undefined): void => {
  if (mayCall(offer, person)) {
    return;
  }
  if (person === undefined) {
    throw new Problem(HttpStatus.unauthorized, "Sign in first");
  }
  throw new Problem(HttpStatus.forbidden, `This needs a role that ${person.name} does not have`);
};

const accessOf = ({ resource, operation }: Offer) => resource.accesses.get(operation.name) ?? EVERYBODY;

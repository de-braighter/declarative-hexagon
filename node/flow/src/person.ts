import type { Admitted } from "@de-braighter/hexagon-core";

/** Who acts, as a sign-in knows the person behind a request. Where the person comes from is the sign-in's matter. */
export interface Person {
  /** For people to read, such as in a history. It does not have to be unique. */
  readonly name: string;
  /** Tells this person from everybody else; the name, where the sign-in knows no better. */
  readonly id: string;
  /** Asked only for roles that the contract or the weave file names. */
  readonly has: (role: string) => boolean;
}

/** Whether somebody is among those who may see something. Nobody is where nobody is signed in. */
export const isAdmitted = ({ isEverybody, roles }: Admitted, person: Person | undefined): boolean =>
  person !== undefined && (isEverybody || roles.some((role) => person.has(role)));

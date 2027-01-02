import { type Json, listOfTexts } from "./json.ts";

/** Who may see something: everybody who is signed in, or whoever has one of the roles. */
export interface Admitted {
  readonly isEverybody: boolean;
  /** The roles of which one is enough. */
  readonly roles: readonly string[];
}

/** As the weave file says it: true for everybody, a role, or a list of roles. Without a word nobody is admitted. */
export const admittedOf = (value: Json | undefined): Admitted =>
  value === true ? { isEverybody: true, roles: [] } : { isEverybody: false, roles: listOfTexts(value) };

/** As the model writes it, such as `[LEAD]`. */
export const admittedTextOf = ({ isEverybody, roles }: Admitted): string =>
  isEverybody ? "everybody" : `[${roles.join(", ")}]`;

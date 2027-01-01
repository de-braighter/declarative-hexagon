/** Who acts, as a sign-in knows the person behind a request. Where the person comes from is the sign-in's matter. */
export interface Person {
  /** For people to read, such as in a history. It does not have to be unique. */
  readonly name: string;
  /** Tells this person from everybody else; the name, where the sign-in knows no better. */
  readonly id: string;
  /** Asked only for roles that the contract or the weave file names. */
  readonly has: (role: string) => boolean;
}

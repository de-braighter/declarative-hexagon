/**
 * One mistake of a request against its contract: where it lies, the property it concerns, and its words. A missing
 * or an unknown property lies at its own place `at`, while `path` names the item that should or should not have it.
 */
export interface Mistake {
  readonly path: string;
  readonly property?: string;
  readonly at?: string;
  readonly message: string;
}

/** What a check judges. Only a mistake in a body has a place to name. */
export const Judged = { body: "body", parameters: "parameters" } as const;
export type Judged = (typeof Judged)[keyof typeof Judged];

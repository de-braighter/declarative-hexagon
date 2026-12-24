/** One mistake of a request against its contract: where it lies, the property it concerns, and its words. */
export interface Mistake {
  readonly path: string;
  readonly property?: string;
  readonly message: string;
}

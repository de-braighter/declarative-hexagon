/** A rule or a fact that the language refuses. Java refuses the same with an IllegalArgumentException. */
export class InvalidRule extends Error {
  constructor(message: string) {
    super(message);
    this.name = "InvalidRule";
  }
}

/** Refuses unless the condition holds. Whether that is at compilation or evaluation, the caller knows. */
export function require(condition: boolean, message: string): asserts condition {
  if (!condition) {
    throw new InvalidRule(message);
  }
}

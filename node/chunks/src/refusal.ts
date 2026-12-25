/** What the worker refuses: a binding, a state or a delivery that breaks its protocol. */
export class ChunkRefusal extends Error {
  override readonly name = "ChunkRefusal";
}

/** Refuses with the message, in Java's words, unless the condition holds. */
export function refuseUnless(condition: boolean, message: string): asserts condition {
  if (!condition) {
    throw new ChunkRefusal(message);
  }
}

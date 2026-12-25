// What a value read from outside is, as far as the builder asks.

export type Entries = Record<string, unknown>;

/** An object that is no list. A day counts, since it is an object of JavaScript. */
export const isObject = (value: unknown): value is Entries =>
  value !== null && typeof value === "object" && !Array.isArray(value);

/** An object of members, as a definition and its data write one: no list and no day. */
export const isRecord = (value: unknown): value is Entries => isObject(value) && !(value instanceof Date);

const WHOLE_NUMBER = /^(0|[1-9]\d*)$/;
/**
 * JavaScript moves a key that is a whole number before the others, so an object does not keep it in
 * its place.
 */
export const isWholeNumber = (key: string): boolean => WHOLE_NUMBER.test(key);

/**
 * What a thrown value says. Code of this module throws an Error; a host's image loader may throw
 * anything.
 */
export const messageOf = (thrown: unknown): string =>
  thrown instanceof Error ? thrown.message : String(thrown);

/** How deep the objects and lists of a definition, a theme, a shape or the data may lie in one another. */
const MOST_NESTED = 100;
const isContainer = (value: unknown): value is Entries | unknown[] => Array.isArray(value) || isRecord(value);
const membersOf = (container: Entries | unknown[]): (Entries | unknown[])[] =>
  Object.values(container).filter(isContainer);

/**
 * Refuses a value whose objects and lists lie deeper in one another than a reader may follow. It
 * walks level by level, so a value of any depth is refused by these words and not by the stack.
 * An object or a list is walked once, where it is first met: a value that holds one twice, or
 * itself, costs no more and is not refused for that.
 */
export function refuseTooDeep(value: unknown, what: string, mostNested = MOST_NESTED): void {
  const met = new Set<unknown>();
  const isMetFirst = (container: unknown): boolean => {
    const isNew = !met.has(container);
    met.add(container);
    return isNew;
  };
  let level = [value].filter(isContainer).filter(isMetFirst);
  for (let depth = 1; level.length > 0; depth += 1) {
    if (depth > mostNested) {
      throw new Error(`${what}: nested too deep`);
    }
    level = level.flatMap(membersOf).filter(isMetFirst);
  }
}

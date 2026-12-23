// What a value read from outside is, as far as the builder asks.

export type Entries = Record<string, unknown>;

/** An object that is no list. A day counts, since it is an object of JavaScript. */
export const isObject = (value: unknown): value is Entries =>
  value !== null && typeof value === "object" && !Array.isArray(value);

/** An object of members, as a definition and its data write one: no list and no day. */
export const isRecord = (value: unknown): value is Entries =>
  isObject(value) && !(value instanceof Date);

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

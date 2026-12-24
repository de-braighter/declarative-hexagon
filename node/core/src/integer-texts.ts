/**
 * The texts of the whole numbers that a JavaScript number cannot hold exactly, such as 9223372036854775807, by
 * their holder and key. The Java build holds every digit, so a value must come back as it was sent, and a bound
 * of a contract must hold as it is written.
 */
const integerTextsByHolder = new WeakMap<object, Map<string, string>>();

export const noteIntegerText = (holder: object, key: string, text: string): void => {
  integerTextsByHolder.set(
    holder,
    (integerTextsByHolder.get(holder) ?? new Map<string, string>()).set(key, text),
  );
};

export const integerTextAt = (holder: object, key: string): string | undefined =>
  integerTextsByHolder.get(holder)?.get(key);

/** Drops the text of a key whose number was changed. */
export const forgetIntegerText = (holder: object, key: string): void => {
  integerTextsByHolder.get(holder)?.delete(key);
};

/** Carries the integer texts of one object to a copy of it, for the keys the copy still holds unchanged. */
export const carryIntegerTexts = (from: object, to: object, keys: readonly string[]): void => {
  for (const key of keys) {
    const text = integerTextAt(from, key);
    if (text !== undefined) {
      noteIntegerText(to, key, text);
    }
  }
};

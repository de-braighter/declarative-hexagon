import { randomBytes } from "node:crypto";
import { Charset } from "./charset.ts";

const SECRET_BYTES = 32;

/** How long something is kept: gone after its life in any case, and after the idle time if nobody asked for it. */
export interface Keeping {
  readonly lifeMilliseconds: number;
  readonly idleMilliseconds: number;
  /** How many there may be. The oldest one goes first. */
  readonly limit: number;
}

/**
 * Keeps something for a while under a secret that nobody can guess, as Java's Store. It lives in the memory of this
 * process, so a restart ends everything in it.
 */
export interface Kept<Value> {
  /** Keeps the value under a new secret, and returns the secret. */
  readonly keep: (value: Value) => string;
  /** Keeps the value under a name from elsewhere; false if there is something already. */
  readonly keepAs: (name: string, value: Value) => boolean;
  readonly find: (secret: string | undefined) => Value | undefined;
  /** Finds it for the last time. */
  readonly take: (secret: string | undefined) => Value | undefined;
}

interface Entry<Value> {
  readonly value: Value;
  readonly end: number;
  readonly used: number;
}

export const keptOf = <Value>(keeping: Keeping, now: () => number = Date.now): Kept<Value> => {
  const entries = new Map<string, Entry<Value>>();
  const isOver = (entry: Entry<Value>): boolean =>
    now() >= entry.end || now() >= entry.used + keeping.idleMilliseconds;
  const keepAs = (name: string, value: Value): boolean => {
    for (const [secret, entry] of entries) {
      if (isOver(entry)) {
        entries.delete(secret);
      }
    }
    if (entries.has(name)) {
      return false;
    }
    const oldest = entries.keys().next();
    if (entries.size >= keeping.limit && oldest.done !== true) {
      entries.delete(oldest.value);
    }
    entries.set(name, { value, end: now() + keeping.lifeMilliseconds, used: now() });
    return true;
  };
  const find = (secret: string | undefined): Value | undefined => {
    const entry = secret === undefined ? undefined : entries.get(secret);
    if (secret === undefined || entry === undefined) {
      return undefined;
    }
    if (isOver(entry)) {
      entries.delete(secret);
      return undefined;
    }
    // Java puts the entry anew in its place, which keeps the order of the map.
    entries.set(secret, { ...entry, used: now() });
    return entry.value;
  };
  return {
    keep: (value) => {
      const secret = randomBytes(SECRET_BYTES).toString(Charset.base64url);
      keepAs(secret, value);
      return secret;
    },
    keepAs,
    find,
    take: (secret) => {
      const found = find(secret);
      if (secret !== undefined) {
        entries.delete(secret);
      }
      return found;
    },
  };
};

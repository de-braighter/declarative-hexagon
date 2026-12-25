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

export const keptOf = <Value>(keeping: Keeping, now: () => number = Date.now): Kept<Value> =>
  new Keeper<Value>(keeping, now);

/** The entries in the order they came, which Java's LinkedHashMap keeps too. */
class Keeper<Value> implements Kept<Value> {
  readonly #entries = new Map<string, Entry<Value>>();
  readonly #keeping: Keeping;
  readonly #now: () => number;

  constructor(keeping: Keeping, now: () => number) {
    this.#keeping = keeping;
    this.#now = now;
  }

  readonly keep = (value: Value): string => {
    const secret = randomBytes(SECRET_BYTES).toString(Charset.base64url);
    this.keepAs(secret, value);
    return secret;
  };

  readonly keepAs = (name: string, value: Value): boolean => {
    this.#dropOver();
    if (this.#entries.has(name)) {
      return false;
    }
    const oldest = this.#entries.keys().next();
    if (this.#entries.size >= this.#keeping.limit && oldest.done !== true) {
      this.#entries.delete(oldest.value);
    }
    this.#entries.set(name, { value, end: this.#now() + this.#keeping.lifeMilliseconds, used: this.#now() });
    return true;
  };

  readonly find = (secret: string | undefined): Value | undefined => {
    const entry = secret === undefined ? undefined : this.#entries.get(secret);
    if (secret === undefined || entry === undefined) {
      return undefined;
    }
    if (this.#isOver(entry)) {
      this.#entries.delete(secret);
      return undefined;
    }
    // Java puts the entry anew in its place, which keeps the order of the map.
    this.#entries.set(secret, { ...entry, used: this.#now() });
    return entry.value;
  };

  readonly take = (secret: string | undefined): Value | undefined => {
    const found = this.find(secret);
    if (secret !== undefined) {
      this.#entries.delete(secret);
    }
    return found;
  };

  #dropOver(): void {
    for (const [secret, entry] of this.#entries) {
      this.#dropIfOver(secret, entry);
    }
  }

  #dropIfOver(secret: string, entry: Entry<Value>): void {
    if (this.#isOver(entry)) {
      this.#entries.delete(secret);
    }
  }

  #isOver(entry: Entry<Value>): boolean {
    return this.#now() >= entry.end || this.#now() >= entry.used + this.#keeping.idleMilliseconds;
  }
}

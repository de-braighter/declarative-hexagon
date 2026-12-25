import { fail, JavaException, JavaFailure } from "./java-exception.ts";
import { nimbusObjectOf } from "./nimbus-json.ts";
import { answerOf } from "./provider-call.ts";
import { type Key, keysOfSet } from "./provider-key.ts";

export type { Key } from "./provider-key.ts";

/** The most bytes that the keys of a provider may take, as Java reads them. */
const MAX_KEY_BYTES = 1 << 20;
const MINUTE = 60_000;
/** How long Nimbus's source of keys keeps them, and how soon after a refresh it asks again for an unknown key. */
const KEPT_FOR = 5 * MINUTE;
const WINDOW = MINUTE / 2;
/** The keys of the provider, read when a token needs them and kept for a while, as Nimbus's JWKSourceBuilder. */
export interface KeySet {
  /** The keys now, read again where none is kept or the kept ones are old. */
  readonly keys: () => Promise<readonly Key[]>;
  /** The keys read again, for a key that the kept ones lack; refused where they were read twice just now. */
  readonly keysAgain: () => Promise<readonly Key[]>;
  /** Whether the provider answered when its keys were asked for the last time, as Java's keysAreKnown. */
  readonly isAnswering: () => boolean;
}

/** Whether the last read of the keys got an answer, whatever its body held. */
interface Heard {
  isAnswering: boolean;
}

export const keySetOf = (address: string, now: () => number): KeySet => {
  let kept: { keys: readonly Key[]; readAt: number } | undefined;
  const limit = { opensAt: Number.NEGATIVE_INFINITY, left: 0 };
  const heard: Heard = { isAnswering: false };
  const read = async (): Promise<readonly Key[]> => {
    takeTurn(limit, now());
    kept = { keys: await keysAt(address, heard), readAt: now() };
    return kept.keys;
  };
  return {
    keys: () => (kept !== undefined && now() - kept.readAt < KEPT_FOR ? Promise.resolve(kept.keys) : read()),
    keysAgain: read,
    isAnswering: () => heard.isAnswering,
  };
};

/**
 * Nimbus's RateLimitedJWKSetSource: two reads within a window of 30 seconds from the first, and a refusal past
 * them, so that tokens with unknown keys cannot make the application ask the provider without end.
 */
const takeTurn = (limit: { opensAt: number; left: number }, now: number): void => {
  if (limit.opensAt <= now) {
    limit.opensAt = now + WINDOW;
    limit.left = 1;
    return;
  }
  if (limit.left <= 0) {
    fail(JavaException.rateLimitReached, "the keys were read twice just now");
  }
  limit.left -= 1;
};

/** A provider that answers without end would otherwise fill the memory of the application. */
const keysAt = async (address: string, heard: Heard): Promise<readonly Key[]> => {
  heard.isAnswering = false;
  const body = await bodyAt(address);
  heard.isAnswering = true;
  try {
    return keysOfSet(nimbusObjectOf(new TextDecoder().decode(body)));
  } catch (error) {
    return fail(
      JavaException.keySetParse,
      error instanceof Error ? error.message : "Unable to parse JWK set",
    );
  }
};

const bodyAt = async (address: string): Promise<Uint8Array> => {
  try {
    const answer = await answerOf(address, { limit: MAX_KEY_BYTES });
    if (answer.status < LOWEST_SUCCESS || answer.status > HIGHEST_SUCCESS) {
      fail(JavaException.keySetRetrieval, `HTTP ${answer.status}`);
    }
    return answer.body;
  } catch (error) {
    if (error instanceof JavaFailure) {
      throw error;
    }
    return fail(JavaException.keySetRetrieval, String(error));
  }
};

const LOWEST_SUCCESS = 200;
const HIGHEST_SUCCESS = 299;

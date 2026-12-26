import { createHash } from "node:crypto";

/** What NATS takes for an address: words with dots between them, without its wildcards and its own beginning. */
const ADDRESS = /^(?!\$)[^\s.*>]+(\.[^\s.*>]+)*$/;

/** What a channel's address has to be for NATS, or undefined where it is that. */
export const addressProblemOf = (channel: string): string | undefined =>
  ADDRESS.test(channel)
    ? undefined
    : `the broker cannot carry the channel '${channel}': NATS needs words with dots between them, without spaces, * and >`;

const OTHER_SIGNS = /[^A-Za-z0-9]+/g;
const LONGEST_READABLE = 120;
const HASH_SIGNS = 12;

/**
 * The name under which the broker remembers how far a receiver is. It is the same after every start and in both
 * builds, so an application goes on where it was. NATS allows few signs, so a hash keeps two receivers apart whose
 * readable names are the same.
 */
export const consumerNameOf = (application: string, subscription: string): string => {
  const whole = `${application} ${subscription}`;
  const readable = whole.replace(OTHER_SIGNS, "-").slice(0, LONGEST_READABLE);
  return `${readable}-${createHash("sha256").update(whole).digest("hex").slice(0, HASH_SIGNS)}`;
};

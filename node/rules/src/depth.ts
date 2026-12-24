import { require } from "./invalid.ts";

/** The most levels of one expression text, as BOUNDS.md defines them (W2). */
export const MAX_DEPTH = 200;

const DEEPER = `expression deeper than ${MAX_DEPTH} levels`;

/** What a parser keeps of the depth: how far it has descended now, and the depth of the form it read last. */
export interface Depths {
  nesting: number;
  last: number;
}

/** Records the depth of the form just read, and refuses it past the bound. */
export function measure(depths: Depths, depth: number): void {
  require(depth <= MAX_DEPTH, DEEPER);
  depths.last = depth;
}

/**
 * Reads a nested form one level down. Each level adds at least one to the depth of the whole text,
 * so a nesting past the bound refuses the text early, before the stack can overflow.
 */
export function descend<Read>(depths: Depths, read: () => Read): Read {
  depths.nesting += 1;
  require(depths.nesting <= MAX_DEPTH, DEEPER);
  const value = read();
  depths.nesting -= 1;
  return value;
}

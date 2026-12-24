/** What one step of reading UTF-8 gives: the text it read, where the next one starts, and whether it was the last. */
export interface Step {
  readonly text: string;
  readonly next: number;
  readonly isLast?: boolean;
}

/** What stands for a malformed sequence. */
export const REPLACEMENT = "\uFFFD";

const CONTINUATION_MASK = 0xc0;
export const CONTINUATION = 0x80;
/** The bits that a continuation byte carries, and how many. */
export const SIX_BITS = 0x3f;
export const BITS = 6;

/** How many bytes a character of UTF-8 takes, by the count of them. */
export const Bytes = { one: 1, two: 2, three: 3, four: 4 } as const;

export const isContinuation = (byte: number | undefined): boolean =>
  byte !== undefined && (byte & CONTINUATION_MASK) === CONTINUATION;

export const replacementStepOf = (next: number, isLast = false): Step =>
  isLast ? { text: REPLACEMENT, next, isLast } : { text: REPLACEMENT, next };

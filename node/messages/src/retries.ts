/** The pauses before a message comes again, in milliseconds. The last one stands for every later one. */
const PAUSES = [1_000, 5_000, 15_000, 30_000, 60_000] as const;
const LONGEST_PAUSE = 60_000;

/** After how many tries a receiver sets a message aside. */
export const MOST_ATTEMPTS = PAUSES.length + 1;

/** The pause after a try that failed, counted from 1. */
export const pauseAfter = (attempt: number): number => PAUSES[attempt - 1] ?? LONGEST_PAUSE;

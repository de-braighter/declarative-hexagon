/** A minute in nanoseconds, as the clock counts. */
const MINUTE = 60_000_000_000n;
const NANOSECONDS_IN_A_SECOND = 1_000_000_000n;

interface Window {
  readonly start: bigint;
  readonly calls: number;
}

/** How long one person has to wait for the next call, in seconds, or 0 where it may happen now. */
export type WaitOf = (person: string) => number;

/**
 * How many calls one person can make in a minute, as Java's Limit counts them: an agent that goes round in circles
 * should not wear out the application.
 * @param clock in nanoseconds, from any beginning
 */
export const limitOf = (most: number, clock: () => bigint): WaitOf => {
  const windowsByPerson = new Map<string, Window>();
  return (person) => {
    const now = clock();
    for (const [someone, window] of windowsByPerson) {
      if (now - window.start >= MINUTE) {
        windowsByPerson.delete(someone);
      }
    }
    const window = windowsByPerson.get(person) ?? { start: now, calls: 0 };
    if (window.calls >= most) {
      return Number((MINUTE - (now - window.start)) / NANOSECONDS_IN_A_SECOND) + 1;
    }
    windowsByPerson.set(person, { start: window.start, calls: window.calls + 1 });
    return 0;
  };
};

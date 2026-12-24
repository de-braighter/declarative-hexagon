/** Sorted texts without repeats, as Java's TreeSet keeps them. */
export const sortedOf = (texts: Iterable<string>): string[] => [...new Set(texts)].sort();

/** The problems of one weave file, raised as the Java build raises them: the first file with problems ends the read. */
export class Raised extends Error {
  override readonly name = "Raised";
  readonly file: string;
  readonly problems: readonly string[];

  constructor(file: string, problems: readonly string[]) {
    super(`${file}:\n- ${problems.join("\n- ")}`);
    this.file = file;
    this.problems = problems;
  }
}

/** Raises the problems of a file, if it has any. */
export const raise = (file: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new Raised(file, problems);
  }
};

/** Sorted texts, as Java's TreeSet keeps them. */
export const sortedOf = (texts: Iterable<string>): string[] => [...new Set(texts)].sort();

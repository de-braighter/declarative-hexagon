/**
 * The handwritten code of the library for the Node.js build, as Library.java registers it for Java: the
 * business rule that a loan runs for at most four weeks. The start loads it with --code.
 */
interface LoanCall {
  readonly input: { readonly days?: unknown };
}

interface Tools {
  problemOf(status: number, detail: string): Error;
}

const MOST_DAYS = 28;
const UNPROCESSABLE = 422;

export const hooks = {
  atMostFourWeeks: (call: LoanCall, tools: Tools): void => {
    // The contract has checked that the days are a whole number from 1 to 3650 before the use case runs.
    if (typeof call.input.days === "number" && call.input.days > MOST_DAYS) {
      throw tools.problemOf(UNPROCESSABLE, "A loan runs for at most 28 days");
    }
  },
};

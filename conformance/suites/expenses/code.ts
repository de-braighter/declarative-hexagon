/**
 * The handwritten code that ExpensesNodeTest gives the Node.js build, as ExpensesSuite registers it in Java: the
 * hook witness tells the test which operation ran for whom. The test keeps what it hears, so the hook calls it.
 */
const witnesses = process.env.HEXAGON_WITNESS;

interface Witnessed {
  readonly operation: { readonly name: string };
  readonly person?: { readonly name: string };
}

export const hooks = {
  witness: async (call: Witnessed): Promise<void> => {
    if (witnesses === undefined) {
      throw new Error("HEXAGON_WITNESS names no address of the test's witness");
    }
    const seen = `${call.operation.name} by ${call.person?.name ?? "nobody"}`;
    const answer = await fetch(witnesses, { method: "POST", body: seen });
    if (!answer.ok) {
      throw new Error(`The witness of the test answered ${answer.status}`);
    }
  },
};

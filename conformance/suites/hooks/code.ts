/**
 * The handwritten code that HookOrderTest gives the Node.js build: each hook tells the test its name and the
 * operation of the call, so the test can compare the order with Java's.
 */
const trace = process.env.HEXAGON_TRACE;

const tracingHookOf =
  (name: string) =>
  async (call: { readonly operation: { readonly name: string } }): Promise<void> => {
    if (trace === undefined) {
      throw new Error("HEXAGON_TRACE names no address of the test");
    }
    const answer = await fetch(`${trace}?${name}.${call.operation.name}`);
    if (!answer.ok) {
      throw new Error(`The test answered ${answer.status}`);
    }
  };

export const hooks = {
  useBefore: tracingHookOf("useBefore"),
  useAfter: tracingHookOf("useAfter"),
  storeBefore: tracingHookOf("storeBefore"),
  storeAfter: tracingHookOf("storeAfter"),
};

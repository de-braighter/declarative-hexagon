/**
 * The handwritten code that HookChangeTest gives the Node.js build, as the test registers the same hooks in Java:
 * stamp changes the item in place, replace gives the store another item, and refuse ends the call.
 */
interface Item {
  [name: string]: unknown;
}

interface HookCall {
  input: Item;
}

interface Tools {
  problemOf(status: number, detail: string): Error;
}

const UNPROCESSABLE = 422;

export const hooks = {
  stamp: (call: HookCall): void => {
    call.input.note = "stamped";
    call.input.price = 2;
  },
  replace: (call: HookCall): void => {
    if (call.input.title === "replace me") {
      call.input = { ...call.input, title: "Replaced" };
    }
  },
  refuse: (_call: HookCall, tools: Tools): void => {
    throw tools.problemOf(UNPROCESSABLE, "Not today");
  },
};

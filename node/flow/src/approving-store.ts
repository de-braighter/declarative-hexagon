import type { Resource } from "@de-braighter/hexagon-core";
import { checkApproval } from "./approval.ts";
import type { Store } from "./part.ts";

/** The store that writes only what the rules have approved, looked at after every hook, as Java's store does itself. */
export const approvingStoreOf = (resource: Resource, driven: Store): Store => ({
  ...driven,
  create: async (call) => {
    checkApproval(resource, call);
    await driven.create(call);
  },
  update: async (call) => {
    checkApproval(resource, call);
    await driven.update(call);
  },
});

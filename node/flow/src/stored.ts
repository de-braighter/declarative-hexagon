import type { JsonObject } from "@de-braighter/hexagon-core";
import { Operations } from "@de-braighter/hexagon-core";
import { type Call, type IdCall, innerCallOf } from "./call.ts";
import type { HookedStore } from "./hooked-store.ts";
import { changedProblemOf, notFoundProblemOf } from "./problem.ts";
import { isAccepted, onlyTagsOf } from "./tags.ts";

/** The item that the store holds under an id, read for the person of the call; there is none, the call ends with 404. */
export const storedOf = async (
  driven: HookedStore,
  id: string,
  outer: Call<unknown, unknown>,
): Promise<JsonObject> => {
  const read: IdCall = innerCallOf(Operations.read, id, outer);
  await driven.read(read);
  if (read.output === undefined) {
    throw notFoundProblemOf(id);
  }
  return read.output;
};

/**
 * Ends the call if the caller knows only an old version of the item. From here on the call stands for this one
 * version, also if the caller accepts any, so what is read next and what is written belong together.
 */
export const pinRevision = async (
  driven: HookedStore,
  call: Call<unknown, unknown>,
  id: string,
): Promise<void> => {
  if (call.expected === undefined) {
    return;
  }
  const snapshot = await driven.snapshotOf(id, call.person);
  if (snapshot === undefined) {
    throw notFoundProblemOf(id);
  }
  if (!isAccepted(call.expected, snapshot.revision)) {
    throw changedProblemOf();
  }
  call.expected = onlyTagsOf(snapshot.revision);
};

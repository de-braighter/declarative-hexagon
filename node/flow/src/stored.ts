import type { JsonObject } from "@de-braighter/hexagon-core";
import { Operations } from "@de-braighter/hexagon-core";
import { type Call, callOf, type IdCall } from "./call.ts";
import type { Store } from "./part.ts";
import { changedProblemOf, notFoundProblemOf } from "./problem.ts";
import { isAccepted, onlyTagsOf } from "./tags.ts";

/** The item that the store holds under an id; there is none, the call ends with 404. */
export const storedOf = async (driven: Store, id: string): Promise<JsonObject> => {
  const read: IdCall = callOf(Operations.read, id);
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
export const pinRevision = async (driven: Store, call: Call<unknown, unknown>, id: string): Promise<void> => {
  if (call.expected === undefined) {
    return;
  }
  const snapshot = await driven.snapshotOf(id);
  if (snapshot === undefined) {
    throw notFoundProblemOf(id);
  }
  if (!isAccepted(call.expected, snapshot.revision)) {
    throw changedProblemOf();
  }
  call.expected = onlyTagsOf(snapshot.revision);
};

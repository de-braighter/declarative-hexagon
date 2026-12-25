import type { Json } from "@de-braighter/hexagon-core";
import type { Drawing } from "./drawing.ts";
import { namesOf } from "./node-text.ts";

/** Names each difference of a name that the contract does not know. */
export const reportUnknown = (
  drawing: Drawing,
  where: string,
  own: Json | undefined,
  known: ReadonlySet<string>,
  kind: string,
): void => {
  for (const name of namesOf(own)) {
    if (!known.has(name)) {
      drawing.problems.push(`${where}: the contract has no ${kind} '${name}'`);
    }
  }
};

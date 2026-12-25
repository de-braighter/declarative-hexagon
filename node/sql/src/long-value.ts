import type { JsonObject } from "@de-braighter/hexagon-core";
import { numberTextAt } from "@de-braighter/hexagon-flow";

/**
 * The whole number at a key with all its digits, as the Java build reads limit and offset by asLong. The contract
 * has made it a whole number within the range of a long before, so asLong keeps it as it is.
 */
export const longAt = (holder: JsonObject, key: string): bigint | undefined => {
  const value = holder[key];
  return typeof value === "number" ? BigInt(numberTextAt(holder, key, value)) : undefined;
};

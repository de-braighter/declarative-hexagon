import type { JsonObject } from "@de-braighter/hexagon-core";
import { textOfJson } from "@de-braighter/hexagon-flow";

/**
 * The members of the lines between this build and a test's broker. The process writes subscribe before it listens,
 * then publish and delivered; the test writes deliver and published. A number pairs each line with its answer.
 */
export const StdioWord = {
  subscribe: "subscribe",
  publish: "publish",
  published: "published",
  deliver: "deliver",
  delivered: "delivered",
  subscription: "subscription",
  number: "number",
  payload: "payload",
  failure: "failure",
} as const;
export type StdioWord = (typeof StdioWord)[keyof typeof StdioWord];

/** One line, with every digit of the payload's numbers, as Jackson reads them on the other side. */
export const lineOf = (members: JsonObject): string => textOfJson(members);

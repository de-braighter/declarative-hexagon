import {
  EVERYBODY,
  type JsonObject,
  type Operation,
  Operations,
  objectOfMembers,
  segmentOf,
} from "@de-braighter/hexagon-core";
import type { Offer } from "@de-braighter/hexagon-rest";

/** A text that ends a sentence already, so no point follows it. */
const ENDS_A_SENTENCE = /[.!?]$/;

/** What a tool does, in words, as Java's Tool says it. @param together the operations offered at the same path */
export const descriptionOf = (offer: Offer, together: readonly Operation[]): string => {
  const { resource, operation } = offer;
  const words = [ownWordsOf(offer)];
  words.push(...doingOf(offer));
  const isVersioned = resource.versioning.expected;
  if (operation.name === Operations.create.name && !together.some(isDelete)) {
    words.push("Nothing deletes it again, so create nothing only to try it out.");
  }
  // The same for everybody, so nobody learns here what others may do.
  if (operation.name === Operations.list.name && together.some((one) => !isOpen(offer, one))) {
    words.push("What has no tool here does not exist, or this person may not do it.");
  }
  if (isVersioned && operation.isOnItem && operation.name !== Operations.read.name && together.some(isRead)) {
    words.push("Read the item first, for its version.");
  }
  return words.join(" ");
};

/** What the contract says of the operation as a sentence, or else what the plain words say. */
const ownWordsOf = (offer: Offer): string => {
  const said = offer.resource.words.get(offer.operation.name) ?? "";
  if (said === "") {
    return plainOf(offer);
  }
  return ENDS_A_SENTENCE.test(said) ? said : `${said}.`;
};

const isDelete = (operation: Operation): boolean => operation.name === Operations.delete.name;
const isRead = (operation: Operation): boolean => operation.name === Operations.read.name;
const isOpen = (offer: Offer, operation: Operation): boolean =>
  (offer.resource.accesses.get(operation.name) ?? EVERYBODY).isOpen;

/** What a change replaces, which state an action needs and leaves, and what a read answers beside the item. */
const doingOf = (offer: Offer): readonly string[] => {
  const { resource, operation } = offer;
  if (operation.name === Operations.update.name) {
    return ["It replaces the whole item, so give every value that has to stay."];
  }
  if (operation.isAction) {
    const transition = resource.actions.get(segmentOf(operation));
    const from = transition?.from.join(" or ") ?? "";
    return [
      `Possible while ${resource.state ?? "null"} is ${from}. Afterwards it is ${transition?.to ?? "null"}.`,
    ];
  }
  if (operation.name === Operations.read.name && resource.versioning.expected) {
    return ["It also answers the version, which a change of the item needs."];
  }
  return [];
};

const plainOf = (offer: Offer): string => {
  const item = offer.resource.name;
  const { path, operation } = offer;
  switch (operation.name) {
    case Operations.list.name:
      return `Lists the items of ${path} (${item}).`;
    case Operations.create.name:
      return `Creates a new item in ${path} (${item}).`;
    case Operations.read.name:
      return `Reads one item of ${path} (${item}).`;
    case Operations.update.name:
      return `Changes one item of ${path} (${item}).`;
    case Operations.delete.name:
      return `Deletes one item of ${path} (${item}).`;
    default:
      return `Does '${segmentOf(operation)}' with one item of ${path} (${item}).`;
  }
};

/** So that a client can ask its person before something changes. */
export const annotationsOf = (operation: Operation): JsonObject => {
  if (operation.name === Operations.list.name || operation.name === Operations.read.name) {
    return objectOfMembers([
      ["readOnlyHint", true],
      ["openWorldHint", false],
    ]);
  }
  const isReplacing = operation.name === Operations.update.name || operation.name === Operations.delete.name;
  return objectOfMembers([
    ["readOnlyHint", false],
    ["destructiveHint", isReplacing],
    ...(isReplacing ? [["idempotentHint", true] as const] : []),
    ["openWorldHint", false],
  ]);
};

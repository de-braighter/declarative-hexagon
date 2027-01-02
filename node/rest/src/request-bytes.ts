import { Operations } from "@de-braighter/hexagon-core";
import type { Gate, Offer } from "@de-braighter/hexagon-flow";
import { DEFAULT_MAX_REQUEST_BYTES } from "./body.ts";

/** How many bytes the request of a method to a path may hold. */
export type RequestBytesAt = (method: string, path: string) => number;

/** Base64 writes three bytes as four signs. */
const BYTES_OF_A_GROUP = 3;
const SIGNS_OF_A_GROUP = 4;

/**
 * How many bytes a call may hold: as many as every other one, and for a new file also its largest content in base64.
 * @param maxRequestBytes what any other request may hold
 */
export const requestBytesOf = ({ resource, operation }: Offer, maxRequestBytes: number): number =>
  resource.files === undefined || operation.name !== Operations.create.name
    ? maxRequestBytes
    : maxRequestBytes + Math.ceil(resource.files.maxBytes / BYTES_OF_A_GROUP) * SIGNS_OF_A_GROUP;

/** The same for a server, which reads a request before anybody judges it. */
export const requestBytesIn = (
  gate: Gate,
  maxRequestBytes: number = DEFAULT_MAX_REQUEST_BYTES,
): RequestBytesAt => {
  const bytesByCall = new Map(
    gate.offers
      .filter(({ resource }) => resource.files !== undefined)
      .map((offer) => [
        `${offer.operation.method} ${offer.operation.isOnItem ? "" : offer.path}`,
        requestBytesOf(offer, maxRequestBytes),
      ]),
  );
  return (method, path) => bytesByCall.get(`${method.toLowerCase()} ${path}`) ?? maxRequestBytes;
};

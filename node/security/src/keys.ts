import { createRemoteJWKSet, customFetch, type JWTVerifyGetKey } from "jose";
import { TIMEOUT_MILLISECONDS } from "./metadata.ts";

/** The most bytes that the keys of a provider may take, as Java reads them. */
const MAX_KEY_BYTES = 1 << 20;

/** The keys of the provider, read when a token names one and kept for a while, as Nimbus's source of keys does. */
export const keysOf = (address: string): JWTVerifyGetKey =>
  createRemoteJWKSet(new URL(address), {
    timeoutDuration: TIMEOUT_MILLISECONDS,
    [customFetch]: fetchLimited,
  });

/** A provider that answers without end would otherwise fill the memory of the application. */
const fetchLimited = async (url: string, options: RequestInit): Promise<Response> => {
  const answer = await fetch(url, options);
  const body = await answer.arrayBuffer();
  if (body.byteLength > MAX_KEY_BYTES) {
    throw new Error(`The keys of the provider take more than ${MAX_KEY_BYTES} bytes`);
  }
  return new Response(body, { status: answer.status, headers: answer.headers });
};

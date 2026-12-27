import type { IncomingMessage } from "node:http";
import { Header, type Request, RequestMethod } from "./request.ts";
import type { Target } from "./request-target.ts";
import { textOfEscapes } from "./url-decoding.ts";

/** rawHeaders holds each header as its name followed by its value. */
const NAME_AND_VALUE = 2;

/** Every name of the host that the request holds. */
export const hostsOf = (incoming: IncomingMessage): readonly string[] =>
  [...headersOf(incoming)].filter(([name]) => name === Header.host).map(([, value]) => value);

/** Each header as its name in small letters and its value, in the order sent. */
const headersOf = function* (incoming: IncomingMessage): Generator<readonly [string, string]> {
  for (let position = 0; position + 1 < incoming.rawHeaders.length; position += NAME_AND_VALUE) {
    yield headerAt(incoming.rawHeaders, position);
  }
};

/** The JDK's server, which the Java build answers on, reads a tab in a value as a space: "Bearer<tab>key" too. */
const headerAt = (raw: readonly string[], position: number): readonly [string, string] => [
  (raw[position] ?? "").toLowerCase(),
  (raw[position + 1] ?? "").replaceAll("\t", " "),
];

/** The first value of each header, by its name in small letters, as the endpoint reads them. */
const firstHeadersOf = (incoming: IncomingMessage): ReadonlyMap<string, string> => {
  const headers = new Map<string, string>();
  for (const [name, value] of headersOf(incoming)) {
    if (!headers.has(name)) {
      headers.set(name, value);
    }
  }
  return headers;
};

/** The request as the endpoint takes it. */
export const requestOf = async (
  incoming: IncomingMessage,
  target: Target,
  maxBytes: number,
): Promise<Request> => ({
  method: incoming.method ?? RequestMethod.get,
  path: textOfEscapes(target.path, false),
  ...(target.query === undefined ? {} : { query: target.query }),
  headers: firstHeadersOf(incoming),
  body: await bodyOf(incoming, maxBytes),
});

/** The body as far as the endpoint reads it: one byte more than it takes is enough to refuse it. */
const bodyOf = async (incoming: IncomingMessage, maxBytes: number): Promise<Uint8Array> => {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of incoming) {
    const bytes = Buffer.from(chunk);
    chunks.push(bytes);
    size += bytes.length;
    if (size > maxBytes) {
      break;
    }
  }
  return Buffer.concat(chunks).subarray(0, maxBytes + 1);
};

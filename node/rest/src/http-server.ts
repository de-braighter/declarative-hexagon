import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { MAX_BODY } from "./body.ts";
import type { Endpoint } from "./endpoint.ts";
import type { Request } from "./request.ts";
import { decodedOf } from "./url-decoding.ts";

/** The host the server listens on. The tests reach it there, and nothing else should. */
export const LOOPBACK = "127.0.0.1";

/**
 * This server is for this machine. A web site can give its own name the address of this machine and would then
 * count as the same origin, so only the names of this machine are accepted.
 */
const KNOWN_HOST = /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?$/i;

/** Starts a server on this machine that hands every request to the endpoint. Port 0 picks a free port. */
export const startHttpServer = (endpoint: Endpoint, port: number): Promise<Server> =>
  new Promise((resolve, reject) => {
    const server = createServer((incoming, response) => {
      exchange(endpoint, incoming, response).catch((error: unknown) => failExchange(response, error));
    });
    server.once("error", reject);
    server.listen(port, LOOPBACK, () => resolve(server));
  });

const exchange = async (
  endpoint: Endpoint,
  incoming: IncomingMessage,
  response: ServerResponse,
): Promise<void> => {
  const headers = headersOf(incoming);
  if (!KNOWN_HOST.test(headers.get("host") ?? "")) {
    response.writeHead(HttpStatus.misdirectedRequest).end();
    return;
  }
  const answer = await endpoint(await requestOf(incoming, headers));
  response.statusCode = answer.status;
  for (const [name, value] of Object.entries(answer.headers)) {
    response.setHeader(name, value);
  }
  if (answer.body === undefined || incoming.method === "HEAD") {
    response.end();
    return;
  }
  response.setHeader("Content-Type", answer.contentType ?? "application/json");
  response.end(answer.body);
};

const failExchange = (response: ServerResponse, error: unknown): void => {
  console.error(error);
  if (!response.headersSent) {
    response.writeHead(HttpStatus.internalServerError);
  }
  response.end();
};

/** The first value of each header, by its name in small letters, as the endpoint reads them. */
const headersOf = (incoming: IncomingMessage): ReadonlyMap<string, string> => {
  const headers = new Map<string, string>();
  for (let position = 0; position + 1 < incoming.rawHeaders.length; position += 2) {
    const name = (incoming.rawHeaders[position] ?? "").toLowerCase();
    if (!headers.has(name)) {
      headers.set(name, incoming.rawHeaders[position + 1] ?? "");
    }
  }
  return headers;
};

const requestOf = async (
  incoming: IncomingMessage,
  headers: ReadonlyMap<string, string>,
): Promise<Request> => {
  const target = incoming.url ?? "/";
  const mark = target.indexOf("?");
  const rawPath = mark < 0 ? target : target.slice(0, mark);
  return {
    method: incoming.method ?? "GET",
    path: decodedOf(rawPath, false),
    ...(mark < 0 ? {} : { query: target.slice(mark + 1) }),
    headers,
    body: await bodyOf(incoming),
  };
};

/** The body as far as the endpoint reads it: one byte more than it takes is enough to refuse it. */
const bodyOf = async (incoming: IncomingMessage): Promise<Uint8Array> => {
  const chunks: Buffer[] = [];
  let size = 0;
  for await (const chunk of incoming) {
    const bytes = Buffer.from(chunk);
    chunks.push(bytes);
    size += bytes.length;
    if (size > MAX_BODY) {
      break;
    }
  }
  return Buffer.concat(chunks).subarray(0, MAX_BODY + 1);
};

/** The address of a listening server, as a person or a test calls it. */
export const addressOf = (server: Server): string => {
  const address = server.address();
  const port = typeof address === "object" && address !== null ? address.port : 0;
  return `http://${LOOPBACK}:${port}/`;
};

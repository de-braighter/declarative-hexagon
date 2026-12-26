import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import type { Duplex } from "node:stream";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { MAX_BODY } from "./body.ts";
import type { Endpoint } from "./endpoint.ts";
import { ContentType, Header, type Request, RequestMethod } from "./request.ts";
import { isRefusal, pageOf, type Refusal, type Target, targetOf } from "./request-target.ts";
import { textOfEscapes } from "./url-decoding.ts";

/** The host a server listens on unless it is told another. The tests reach it there, and nothing else should. */
export const LOOPBACK = "127.0.0.1";

/**
 * This server is for this machine. A web site can give its own name the address of this machine and would then
 * count as the same origin, so only the names of this machine are accepted, or the one public address.
 */
const KNOWN_HOST = /^(localhost|127\.0\.0\.1|\[::1\])(:\d+)?$/i;

const isKnownHost = (host: string, publicHost: string | undefined): boolean =>
  publicHost === undefined ? KNOWN_HOST.test(host) : host.toLowerCase() === publicHost.toLowerCase();

/** How long the request line and the headers may be together, as the JDK's HttpServer takes them by default. */
const MAX_HEADER_BYTES = 380 * 1024;

/** The version of HTTP from which on a request must name its host. */
const VERSION_THAT_NAMES_ITS_HOST = "1.1";

/** rawHeaders holds each header as its name followed by its value. */
const NAME_AND_VALUE = 2;

/** Starts a server on this machine that hands every request to the endpoint. Port 0 picks a free port. */
/**
 * @param publicHost the host and port of the public address, such as expenses.example, where one is known
 * @param host the address of this machine to listen on, such as 0.0.0.0 for every one
 */
export const startHttpServer = (
  endpoint: Endpoint,
  port: number,
  publicHost?: string,
  host: string = LOOPBACK,
): Promise<Server> =>
  new Promise((resolve, reject) => {
    // The Host header is judged below, as the JDK's server judges it, not by Node.js.
    const answerRequest = (incoming: IncomingMessage, response: ServerResponse): void => {
      const answerFailure = (error: unknown): void => failExchange(response, error);
      exchange(endpoint, incoming, response, publicHost).catch(answerFailure);
    };
    const server = createServer({ requireHostHeader: false, maxHeaderSize: MAX_HEADER_BYTES }, answerRequest);
    server.on("clientError", answerUnparsed);
    server.once("error", reject);
    server.listen(port, host, () => resolve(server));
  });

const exchange = async (
  endpoint: Endpoint,
  incoming: IncomingMessage,
  response: ServerResponse,
  publicHost: string | undefined,
): Promise<void> => {
  const target = targetOf(incoming.url ?? "/");
  const hosts = hostsOf(incoming);
  const refusal = isRefusal(target) ? target : hostRefusalOf(incoming, hosts);
  if (refusal !== undefined) {
    answerRefusal(incoming, response, refusal);
    return;
  }
  if (!isKnownHost(hosts[0] ?? "", publicHost)) {
    response.writeHead(HttpStatus.misdirectedRequest).end();
    return;
  }
  // The refusal of the target was answered just above, so it is a target here.
  const answer = await endpoint(await requestOf(incoming, target as Target));
  response.statusCode = answer.status;
  for (const [name, value] of Object.entries(answer.headers)) {
    response.setHeader(name, value);
  }
  if (answer.body === undefined || incoming.method === RequestMethod.head) {
    response.end();
    return;
  }
  response.setHeader("Content-Type", answer.contentType ?? ContentType.json);
  response.end(answer.body);
};

/** Two names of the host, or none where the version of HTTP asks for one, are refused before anything is read. */
const hostRefusalOf = (incoming: IncomingMessage, hosts: readonly string[]): Refusal | undefined => {
  if (hosts.length > 1) {
    return { status: HttpStatus.badRequest, words: "Multiple Host headers" };
  }
  if (hosts.length === 0 && incoming.httpVersion >= VERSION_THAT_NAMES_ITS_HOST) {
    return { status: HttpStatus.badRequest, words: "Missing Host header" };
  }
  return undefined;
};

/**
 * Node.js refuses a request whose line it cannot parse, such as one with the target "notes". The JDK's server
 * reads such a line and refuses its target in its own words, so the line is read here as it would read it.
 */
/** The code of Node.js's parser for a head larger than it reads. */
const HEAD_TOO_LARGE = "HPE_HEADER_OVERFLOW";

const answerUnparsed = (
  error: Error & { readonly rawPacket?: Buffer; readonly code?: string },
  socket: Duplex,
): void => {
  if (error.code === HEAD_TOO_LARGE) {
    // The JDK's HttpServer closes the connection without an answer to a head past its limit.
    socket.destroy();
    return;
  }
  const line = error.rawPacket?.toString("latin1").split("\r\n")[0] ?? "";
  const target = REQUEST_LINE.exec(line)?.[1];
  const refusal = target === undefined ? undefined : targetOf(target);
  if (socket.writable && refusal !== undefined && isRefusal(refusal)) {
    socket.end(closingAnswerOf(refusal));
    return;
  }
  if (socket.writable) {
    socket.end("HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n");
  }
};

/** A request line: a method, a target and a version of HTTP. */
const REQUEST_LINE = /^[A-Za-z]+ (\S+) HTTP\/\d\.\d$/;

const failExchange = (response: ServerResponse, error: unknown): void => {
  console.error(error);
  if (!response.headersSent) {
    response.writeHead(HttpStatus.internalServerError);
  }
  response.end();
};

const hostsOf = (incoming: IncomingMessage): readonly string[] =>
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

const requestOf = async (incoming: IncomingMessage, target: Target): Promise<Request> => ({
  method: incoming.method ?? RequestMethod.get,
  path: textOfEscapes(target.path, false),
  ...(target.query === undefined ? {} : { query: target.query }),
  headers: firstHeadersOf(incoming),
  body: await bodyOf(incoming),
});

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

const HEAD = "HEAD";

/** Answers a refused target or host with its page, also to a HEAD, written on the connection as the JDK writes it. */
const answerRefusal = (incoming: IncomingMessage, response: ServerResponse, refusal: Refusal): void => {
  if (incoming.method === HEAD && response.socket !== null) {
    response.socket.end(closingAnswerOf(refusal));
    return;
  }
  response.writeHead(refusal.status, { "Content-Type": ContentType.html }).end(pageOf(refusal));
};

const closingAnswerOf = (refusal: Refusal): string => {
  const page = pageOf(refusal);
  return `HTTP/1.1 ${refusal.status} ${refusal.words}\r\nContent-Type: ${ContentType.html}\r\nContent-Length: ${Buffer.byteLength(page)}\r\nConnection: close\r\n\r\n${page}`;
};

import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";
import type { Duplex } from "node:stream";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { DEFAULT_MAX_REQUEST_BYTES } from "./body.ts";
import type { Endpoint } from "./endpoint.ts";
import { hostsOf, requestOf } from "./incoming-request.ts";
import { ContentType, RequestMethod } from "./request.ts";
import type { RequestBytesAt } from "./request-bytes.ts";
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

/** How a server is reached, and how much it reads. */
export interface ServerOptions {
  /** The host and port of the public address, such as expenses.example, where one is known. */
  readonly publicHost?: string | undefined;
  /** The address of this machine to listen on, such as 0.0.0.0 for every one; this machine only where none is named. */
  readonly host?: string | undefined;
  /** How many bytes a request may hold, as the endpoint judges it, 1 MiB where nothing is said. */
  readonly maxRequestBytes?: number | undefined;
  /** The same for one call where it may differ, such as for a new file; it counts before the number for all. */
  readonly requestBytesAt?: RequestBytesAt | undefined;
}

/** Starts a server on this machine that hands every request to the endpoint. Port 0 picks a free port. */
export const startHttpServer = (
  endpoint: Endpoint,
  port: number,
  options: ServerOptions = {},
): Promise<Server> =>
  new Promise((resolve, reject) => {
    // The Host header is judged below, as the JDK's server judges it, not by Node.js.
    const answerRequest = (incoming: IncomingMessage, response: ServerResponse): void => {
      const answerFailure = (error: unknown): void => failExchange(response, error);
      exchange(endpoint, incoming, response, options).catch(answerFailure);
    };
    const server = createServer({ requireHostHeader: false, maxHeaderSize: MAX_HEADER_BYTES }, answerRequest);
    server.on("clientError", answerUnparsed);
    server.once("error", reject);
    server.listen(port, options.host ?? LOOPBACK, () => resolve(server));
  });

const exchange = async (
  endpoint: Endpoint,
  incoming: IncomingMessage,
  response: ServerResponse,
  { publicHost, maxRequestBytes = DEFAULT_MAX_REQUEST_BYTES, requestBytesAt }: ServerOptions,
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
  const { path } = target as Target;
  const most = requestBytesAt?.(incoming.method ?? "", textOfEscapes(path, false)) ?? maxRequestBytes;
  const answer = await endpoint(await requestOf(incoming, target as Target, most));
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

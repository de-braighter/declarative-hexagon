import { createServer, type Server, type ServerResponse } from "node:http";
import type { AddressInfo } from "node:net";

const NOT_IMPLEMENTED = 501;

/** The host the server listens on. The tests reach it there, and nothing else should. */
export const LOOPBACK = "127.0.0.1";

const PROBLEM_CONTENT_TYPE = "application/problem+json";

/** The same form as the Java build's problems: the status and a detail for a person. */
const notImplementedProblem = JSON.stringify({
  status: NOT_IMPLEMENTED,
  detail: "The Node.js implementation does not serve resources yet.",
});

const answerNotImplemented = (response: ServerResponse): void => {
  response.writeHead(NOT_IMPLEMENTED, { "Content-Type": PROBLEM_CONTENT_TYPE });
  response.end(notImplementedProblem);
};

/** Starts a server that answers every request with 501, until the modules that serve resources exist. */
export const startServer = (port: number): Promise<Server> =>
  new Promise((resolve, reject) => {
    const server = createServer((_request, response) => answerNotImplemented(response));
    server.once("error", reject);
    server.listen(port, LOOPBACK, () => resolve(server));
  });

/** The address of a listening server, as a person or a test calls it. */
export const addressOf = (server: Server): string => {
  // A server that listens on a TCP port answers its address as AddressInfo, never as a text or null.
  const { port } = server.address() as AddressInfo;
  return `http://${LOOPBACK}:${port}/`;
};

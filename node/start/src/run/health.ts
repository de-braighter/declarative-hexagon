import { createServer, type IncomingMessage, type Server, type ServerResponse } from "node:http";

/** What the environment asks of a running application. */
export interface Health {
  /** Whether the process works. If not, it has to be started again. */
  isLive(): boolean;
  /** Whether the application takes calls now. */
  isReady(): boolean;
}

const HealthPath = { live: "/livez", ready: "/readyz" } as const;

const Status = { ok: 200, notFound: 404, methodNotAllowed: 405, unavailable: 503 } as const;
type Status = (typeof Status)[keyof typeof Status];

const READING_METHODS: readonly (string | undefined)[] = ["GET", "HEAD"];

/**
 * A server of its own for these questions, so that no path of a contract is taken. It judges no Host header, since
 * the environment asks by an address that nobody else knows, and it answers nothing but a status.
 */
export const startHealthServer = (health: Health, port: number, host: string): Promise<Server> =>
  new Promise((resolve, reject) => {
    const answer = (request: IncomingMessage, response: ServerResponse): void => {
      response.writeHead(statusOf(health, request), { "Cache-Control": "no-store" }).end();
    };
    const server = createServer(answer);
    server.once("error", reject);
    server.listen(port, host, () => resolve(server));
  });

const statusOf = (health: Health, request: IncomingMessage): Status => {
  if (!READING_METHODS.includes(request.method)) {
    return Status.methodNotAllowed;
  }
  switch (request.url?.split("?")[0]) {
    case HealthPath.live:
      return health.isLive() ? Status.ok : Status.unavailable;
    case HealthPath.ready:
      return health.isReady() && health.isLive() ? Status.ok : Status.unavailable;
    default:
      return Status.notFound;
  }
};

import type { Server } from "node:http";
import { addressOf, LOOPBACK } from "@de-braighter/hexagon-rest";
import { codeOf } from "../code.ts";
import { type Hexagon, hexagonOf } from "../hexagon.ts";
import { startHealthServer } from "./health.ts";
import type { Log } from "./log.ts";
import { type Package, WrongPackage } from "./package-folder.ts";
import { Listen, type Settings } from "./settings.ts";

/** A package that takes calls. */
export interface Running {
  readonly address: string;
  /** Ends the calls under way and then the application. Answers whether every call came to its end in time. */
  stop(): Promise<boolean>;
}

/** No name of a host lets Node.js listen on every address: of IPv6 and IPv4, or of IPv4 alone where the machine has no other. */
const EVERY_ADDRESS = "";

const MILLISECONDS_PER_SECOND = 1000;

/** How often a stopping server closes the connections on which nobody waits for an answer any more. */
const IDLE_SWEEP_MILLISECONDS = 50;

/** What the application is doing, as its health tells it. */
interface State {
  hexagon?: Hexagon;
  isReady: boolean;
}

/** Starts the package. It says how it is from the first moment on, and takes calls once its data is ready. */
export const runPackage = async (found: Package, settings: Settings, log: Log): Promise<Running> => {
  await checkCode(found);
  const host = settings.listen === Listen.all ? EVERY_ADDRESS : LOOPBACK;
  const state: State = { isReady: false };
  const health = { isLive: () => state.hexagon?.isCurrent() ?? true, isReady: () => state.isReady };
  const healthServer =
    settings.healthPort === undefined
      ? undefined
      : await startHealthServer(health, settings.healthPort, host);
  try {
    const hexagon = await startedHexagonOf(found, settings, log);
    state.hexagon = hexagon;
    const server = await hexagon.listen(settings.port, host);
    state.isReady = true;
    const stop = async (): Promise<boolean> => {
      state.isReady = false;
      const isComplete = await endCalls(server, settings.stopSeconds * MILLISECONDS_PER_SECOND);
      if (isComplete) {
        await hexagon.close();
      }
      healthServer?.close();
      return isComplete;
    };
    return { address: addressOf(server), stop };
  } catch (error) {
    healthServer?.close();
    await state.hexagon?.close();
    throw error;
  }
};

/** Loads the hooks before anything has started, so that a module with a mistake counts as a mistake of the package. */
const checkCode = async (found: Package): Promise<void> => {
  try {
    await codeOf(found.code);
  } catch (error) {
    throw new WrongPackage(found.folder, [error instanceof Error ? error.message : String(error)]);
  }
};

const startedHexagonOf = (found: Package, settings: Settings, log: Log): Promise<Hexagon> =>
  hexagonOf({
    weave: found.weave,
    code: found.code,
    environment: settings.start,
    mcp: found.manifest.agents,
    says: log.info,
    ...(found.page === undefined ? {} : { page: found.page }),
    ...(settings.publicAddress === undefined ? {} : { publicAddress: settings.publicAddress }),
  });

/** Takes no new connection and waits for the calls under way, but not longer than the environment allows. */
const endCalls = (server: Server, milliseconds: number): Promise<boolean> =>
  new Promise((resolve) => {
    // A caller may keep its connection open after its answer, and would keep the server open with it.
    const sweep = setInterval(() => server.closeIdleConnections(), IDLE_SWEEP_MILLISECONDS);
    const end = (isComplete: boolean): void => {
      clearInterval(sweep);
      clearTimeout(limit);
      resolve(isComplete);
    };
    const limit = setTimeout(() => {
      server.closeAllConnections();
      end(false);
    }, milliseconds);
    server.close(() => end(true));
  });

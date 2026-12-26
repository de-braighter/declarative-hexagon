import { type ChildProcess, spawn } from "node:child_process";
import { once } from "node:events";
import { createServer } from "node:net";
import { fileURLToPath } from "node:url";

const MAIN = fileURLToPath(new URL("../../src/run/main.ts", import.meta.url));

/** The command hexagon-run as a process of its own, with everything it writes. */
export interface Run {
  readonly process: ChildProcess;
  /** The address after the word listening. */
  readonly address: Promise<string>;
  /** The exit code, once the process has ended. */
  readonly ended: Promise<number | null>;
  /** What it has written to its log so far. */
  log(): string;
}

export const runOf = (folder: string, environment: Readonly<Record<string, string>> = {}): Run => {
  const process = spawn(globalThis.process.execPath, [MAIN, folder], {
    env: { PATH: globalThis.process.env.PATH, PORT: "0", ...environment },
    stdio: ["ignore", "pipe", "pipe"],
  });
  let log = "";
  process.stderr.on("data", (chunk) => {
    log += String(chunk);
  });
  const ended = once(process, "close").then(([code]) => code as number | null);
  const listening = once(process.stdout, "data").then(([line]) => String(line).split(" ")[1]?.trim() ?? "");
  const endedEarly = ended.then((code) => Promise.reject(new Error(`ended with ${code}: ${log}`)));
  const address = Promise.race([listening, endedEarly]);
  address.catch(() => undefined);
  endedEarly.catch(() => undefined);
  return { process, address, ended, log: () => log };
};

/** A port that nobody uses at this moment. */
export const freePortOf = async (): Promise<number> => {
  const server = createServer().listen(0, "127.0.0.1");
  await once(server, "listening");
  const address = server.address();
  server.close();
  await once(server, "close");
  return typeof address === "object" && address !== null ? address.port : 0;
};

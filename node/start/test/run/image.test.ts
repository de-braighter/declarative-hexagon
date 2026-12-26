import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { writeFileSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { setTimeout as pause } from "node:timers/promises";
import { folderOf, NOTES } from "./packages.ts";
import { freePortOf } from "./process.ts";

/** The image of this build, which the test runs only where the variable names one. */
const IMAGE = process.env.HEXAGON_IMAGE;

const docker = (...words: readonly string[]): string =>
  execFileSync("docker", words, { encoding: "utf8", stdio: ["ignore", "pipe", "pipe"] }).trim();

const PATIENCE_MILLISECONDS = 20_000;
const PAUSE_MILLISECONDS = 100;

const waitUntilReady = async (healthPort: number): Promise<void> => {
  const end = Date.now() + PATIENCE_MILLISECONDS;
  while (Date.now() < end) {
    const answer = await fetch(`http://127.0.0.1:${healthPort}/readyz`).catch(() => undefined);
    if (answer?.status === 200) {
      return;
    }
    await pause(PAUSE_MILLISECONDS);
  }
  throw new Error("The container is not ready in time");
};

describe("the image", { skip: IMAGE === undefined ? "HEXAGON_IMAGE names none" : false }, () => {
  it("runs a package that was copied into it, without rights and without a file system to write to", async () => {
    const folder = folderOf(NOTES);
    writeFileSync(join(folder, "Dockerfile"), `FROM ${IMAGE}\nCOPY . /application\n`);
    const tag = "hexagon-image-test";
    docker("build", "--quiet", "--tag", tag, folder);
    const [port, healthPort] = [await freePortOf(), await freePortOf()];
    const address = `http://127.0.0.1:${port}`;
    const container = docker(
      ...["run", "--detach", "--read-only", "--cap-drop", "ALL", "--security-opt", "no-new-privileges"],
      ...["--publish", `127.0.0.1:${port}:8080`, "--publish", `127.0.0.1:${healthPort}:8081`],
      ...["--env", `PUBLIC_ADDRESS=${address}`, "--env", "DATABASE_URL=memory", tag],
    );
    try {
      await waitUntilReady(healthPort);
      assert.equal((await fetch(`${address}/notes`)).status, 200);
      assert.equal((await fetch(`${address}/ui/`)).status, 200);
      docker("stop", container);
      assert.equal(docker("inspect", "--format", "{{.State.ExitCode}}", container), "0");
    } finally {
      docker("rm", "--force", container);
    }
  });
});

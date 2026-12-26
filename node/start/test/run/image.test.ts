import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { describe, it } from "node:test";
import { setTimeout as pause } from "node:timers/promises";
import { type Files, folderOf, NOTES, NOTES_WITHOUT_HOOK } from "./packages.ts";
import { freePortOf } from "./process.ts";

/** An image of a build, which the test runs only where its variable names one, and a package that it can run. */
interface Image {
  readonly variable: string;
  readonly files: Files;
}

const IMAGES: readonly Image[] = [
  { variable: "HEXAGON_NODE_IMAGE", files: NOTES },
  { variable: "HEXAGON_JAVA_IMAGE", files: NOTES_WITHOUT_HOOK },
];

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

/** Copies the package into the image, and answers the tag of the image of the application. */
const applicationImageOf = (image: string, files: Files): string => {
  const folder = folderOf({ ...files, Dockerfile: `FROM ${image}\nCOPY . /application\n` });
  const tag = `${image.replace(/:.*/, "")}-test`;
  docker("build", "--quiet", "--tag", tag, folder);
  return tag;
};

const checkImage = async (image: string, files: Files): Promise<void> => {
  const tag = applicationImageOf(image, files);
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
};

describe("an image runs a package, without rights and without a file system to write to", () => {
  for (const { variable, files } of IMAGES) {
    const image = process.env[variable];
    it(variable, { skip: image === undefined ? "names no image" : false }, () =>
      checkImage(image ?? "", files),
    );
  }
});

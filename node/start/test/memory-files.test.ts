import assert from "node:assert/strict";
import { existsSync, readdirSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { applicationOf, describe as describeFile, memoryFilesOf, modelOf } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { bodyTextOf, type Endpoint } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import { hexagonOf } from "../src/hexagon.ts";

const EXAMPLE = fileURLToPath(new URL("../../../example/", import.meta.url));

/** Every file of a folder of the disk, as a host would keep them by their paths. */
const contentsOf = (folder: string): Record<string, Uint8Array> =>
  Object.fromEntries(
    readdirSync(folder, { recursive: true, encoding: "utf8" })
      .filter((name) => statSync(join(folder, name)).isFile())
      .map((name) => [name, readFileSync(join(folder, name))]),
  );

const EXAMPLES = memoryFilesOf(contentsOf(EXAMPLE));

const get = async (endpoint: Endpoint, path: string) => {
  const answer = await endpoint({ method: "GET", path, headers: new Map(), body: new Uint8Array() });
  return { status: answer.status, text: bodyTextOf(answer) };
};

describe("an application whose files lie in memory", () => {
  const names = readdirSync(EXAMPLE).filter((name) => existsSync(join(EXAMPLE, name, "weave.yaml")));
  for (const name of names) {
    it(`reads the example ${name} as from the disk`, () => {
      const inMemory = applicationOf({ files: EXAMPLES, path: `${name}/weave.yaml` }, "", [], compileRules);
      const onDisk = applicationOf(diskFileOf(join(EXAMPLE, name, "weave.yaml")), "", [], compileRules);
      assert.deepEqual(
        modelOf(inMemory.declarations, `/${name}`),
        modelOf(onDisk.declarations, join(EXAMPLE, name)),
      );
      assert.deepEqual([...inMemory.parts.keys()], [...onDisk.parts.keys()]);
    });
  }
  it("describes itself", () => {
    const description = describeFile({ files: EXAMPLES, path: "tasks/weave.yaml" }, compileRules);
    assert.ok(description);
  });
  it("starts and serves its resources and a page of its own", async () => {
    const files = memoryFilesOf({ ...contentsOf(join(EXAMPLE, "tasks")), "page/index.html": "<p>Mine</p>" });
    const hexagon = await hexagonOf({ weave: "weave.yaml", files, page: "page" });
    try {
      assert.deepEqual(await get(hexagon.endpoint, "/tasks"), { status: 200, text: "[]" });
      assert.deepEqual(await get(hexagon.endpoint, "/ui/"), { status: 200, text: "<p>Mine</p>" });
    } finally {
      await hexagon.close();
    }
  });
  it("names what is missing by its path among the files", async () => {
    const files = memoryFilesOf({ "weave.yaml": "openapi: openapi.yaml\nresources: { /tasks: {} }" });
    await assert.rejects(
      hexagonOf({ weave: "weave.yaml", files }),
      /\/openapi\.yaml: the file cannot be read/,
    );
  });
});

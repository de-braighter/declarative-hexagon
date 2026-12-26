import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { manifestOfText } from "../../src/run/package-manifest.ts";
import { settingsOf } from "../../src/run/settings.ts";

interface Case {
  readonly name: string;
  readonly input: {
    readonly manifest?: string;
    readonly build?: string;
    readonly environment?: Readonly<Record<string, string>>;
  };
  readonly answer: object;
}

const casesOf = (file: string): readonly Case[] =>
  JSON.parse(readFileSync(new URL(`../../../../conformance/running/${file}`, import.meta.url), "utf8")).cases;

describe("the shared cases of package.yaml", () => {
  for (const { name, input, answer } of casesOf("manifests.json")) {
    it(name, () => {
      assert.deepEqual(manifestOfText(input.manifest ?? "", input.build ?? ""), answer);
    });
  }
});

describe("the shared cases of the environment", () => {
  const folder = mkdtempSync(join(tmpdir(), "running-"));
  writeFileSync(join(folder, "password"), "pass word\n");
  for (const { name, input, answer } of casesOf("environments.json")) {
    it(name, () => {
      const environment = Object.fromEntries(
        Object.entries(input.environment ?? {}).map(([key, value]) => [
          key,
          value.replace("{folder}", folder),
        ]),
      );
      assert.deepEqual(settingsOf(environment), answer);
    });
  }
});

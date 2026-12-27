import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import {
  existsSync,
  mkdtempSync,
  readdirSync,
  readFileSync,
  renameSync,
  rmSync,
  writeFileSync,
} from "node:fs";
import { join } from "node:path";
import { after, before, describe, it } from "node:test";
import { fileURLToPath } from "node:url";

const NODE_FOLDER = fileURLToPath(new URL("../..", import.meta.url));
const EXAMPLE = join(NODE_FOLDER, "../example");
const VERSION = "1.2.3";

const PROGRAM = `
import { hexagonOf, type Store } from "@de-braighter/hexagon-start";
const stores = new Map<string, Store>();
const hexagon = await hexagonOf({ weave: process.argv[2] ?? "", code: [process.argv[3] ?? ""], stores });
for (const path of ["/library/books", "/ui/"]) {
  const answer = await hexagon.endpoint({ method: "GET", path, headers: new Map(), body: new Uint8Array() });
  console.log(path, answer.status);
}
await hexagon.close();
`;

/** The folder of a program, below that of the build, so that the packages of others need no second installation. */
const FOLDER = mkdtempSync(join(NODE_FOLDER, ".packed-"));
/** Where the program finds the packages: below node_modules, where Node.js runs no TypeScript. */
const SCOPE = join(FOLDER, "node_modules/@de-braighter");

const manifestOf = (name: string) => JSON.parse(readFileSync(join(SCOPE, name, "package.json"), "utf8"));

const install = (): void => {
  execFileSync(process.execPath, [join(NODE_FOLDER, "release/pack.ts"), VERSION, SCOPE]);
  for (const name of readdirSync(SCOPE)) {
    renameSync(join(SCOPE, name), join(SCOPE, `hexagon-${name}`));
  }
  writeFileSync(join(FOLDER, "program.ts"), PROGRAM);
  writeFileSync(join(FOLDER, "package.json"), '{ "type": "module" }');
};

/** What the compiler says of a program that uses the packages. */
const mistakesOf = (file: string, program: string): string => {
  writeFileSync(join(FOLDER, file), program);
  const compiler = join(NODE_FOLDER, "node_modules/typescript/bin/tsc");
  const settings = ["--ignoreConfig", "--noEmit", "--strict", "--module", "nodenext", "--types", "node"];
  const compiled = spawnSync(process.execPath, [compiler, ...settings, file], {
    cwd: FOLDER,
    encoding: "utf8",
  });
  return compiled.stdout;
};

describe("the packed packages", () => {
  before(install);
  after(() => rmSync(FOLDER, { recursive: true }));

  it("start an application inside a program, with its page", () => {
    const code = `lending.library=${join(EXAMPLE, "library/code.ts")}`;
    const weave = join(EXAMPLE, "lending-local/weave.yaml");
    const said = execFileSync(process.execPath, ["program.ts", weave, code], {
      cwd: FOLDER,
      encoding: "utf8",
    });
    assert.equal(said, "/library/books 200\n/ui/ 200\n");
  });
  it("bring their types", () => {
    assert.equal(mistakesOf("program.ts", PROGRAM), "");
    const wrong = mistakesOf("wrong.ts", PROGRAM.replace("stores }", "stores: 1 }"));
    assert.match(wrong, /'number' is not assignable to type 'ReadonlyMap<string, Store>/);
  });
  it("have commands that run", () => {
    const { bin } = manifestOf("hexagon-start");
    for (const command of ["hexagon-start", "hexagon-run"]) {
      const file = join(SCOPE, "hexagon-start", bin[command]);
      assert.ok(readFileSync(file, "utf8").startsWith("#!/usr/bin/env node\n"));
      const { stderr } = spawnSync(process.execPath, [file, "/nowhere"], { encoding: "utf8" });
      assert.match(stderr, /Usage: hexagon-start|there is no such folder/);
    }
  });
  it("are of one version, may be published, and name a licence", () => {
    for (const name of readdirSync(SCOPE)) {
      const manifest = manifestOf(name);
      assert.equal(manifest.version, VERSION);
      assert.equal(manifest.private, undefined);
      assert.ok(existsSync(join(SCOPE, name, "LICENSE")) && existsSync(join(SCOPE, name, "README.md")));
      for (const [dependency, range] of Object.entries(manifest.dependencies)) {
        assert.equal(range === VERSION, dependency.startsWith("@de-braighter/"), `${name}: ${dependency}`);
      }
    }
  });
});

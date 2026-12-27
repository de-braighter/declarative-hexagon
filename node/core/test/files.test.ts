import { deepStrictEqual, strictEqual, throws } from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { join, posix } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { FileKind, memoryFilesOf, plainPaths } from "../src/index.ts";

const SOURCES = fileURLToPath(new URL("../src/", import.meta.url));
const NODE_MODULE = /from "node:|import\("node:|\bprocess\.|\bBuffer\b/;

describe("the core", () => {
  it("needs nothing of Node.js, so that it also runs in a browser", () => {
    const names = readdirSync(SOURCES).filter((name) =>
      NODE_MODULE.test(readFileSync(join(SOURCES, name), "utf8")),
    );
    deepStrictEqual(names, []);
  });
});

describe("plainPaths", () => {
  it("resolves and relates paths as those of POSIX do", () => {
    for (const segments of [
      ["/a/b", "../c.yaml"],
      ["/a", "/b/./c"],
      ["/", "../../x"],
      ["/a//b/", ""],
      ["/a", "b", "..", "c"],
    ]) {
      strictEqual(plainPaths.resolve(...segments), posix.resolve(...segments));
    }
    for (const [from, to] of [
      ["/a/b", "/a/c/d"],
      ["/", "/a"],
      ["/a", "/a"],
      ["/a/b", "/"],
    ] as const) {
      strictEqual(plainPaths.relative(from, to), posix.relative(from, to));
    }
  });
  it("takes a file and its folder apart, and starts a relative path at the root", () => {
    strictEqual(plainPaths.dirname("/a/b.yaml"), "/a");
    strictEqual(plainPaths.dirname("weave.yaml"), "/");
    strictEqual(plainPaths.basename("/a/b.yaml"), "b.yaml");
    strictEqual(plainPaths.resolve("weave.yaml"), "/weave.yaml");
  });
});

describe("memoryFilesOf", () => {
  const files = memoryFilesOf({
    "weave.yaml": "a: 1",
    "page/index.html": new Uint8Array([1]),
    "page/css/ui.css": "",
  });
  it("knows its files and the folders that they make", () => {
    strictEqual(files.kindOf("/weave.yaml"), FileKind.file);
    strictEqual(files.kindOf("page"), FileKind.folder);
    strictEqual(files.kindOf("/pag"), undefined);
    deepStrictEqual(files.namesIn("/page"), ["index.html", "css"]);
    deepStrictEqual(files.namesIn("/"), ["weave.yaml", "page"]);
    deepStrictEqual(files.bytesOf("page/index.html"), new Uint8Array([1]));
  });
  it("throws for a file that is not there", () => {
    throws(() => files.bytesOf("/openapi.yaml"), /there is no such file/);
  });
});

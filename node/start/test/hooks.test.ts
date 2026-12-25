import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { type Hook, HttpStatus, Problem } from "@de-braighter/hexagon-flow";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { bodyTextOf, endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { codeOf } from "../src/code.ts";
import { servedApplicationOf } from "../src/weave.ts";

const MEMORY = { kind: DatabaseKind.memory } as const;
const HOOKS = fileURLToPath(new URL("../../../conformance/suites/hooks/weave.yaml", import.meta.url));
const SHOP_FLOW = fileURLToPath(new URL("../../../conformance/suites/shop-flow/weave.yaml", import.meta.url));
const TASKS = fileURLToPath(new URL("../../../example/tasks/", import.meta.url));
const CODE = fileURLToPath(new URL("fixtures/code/", import.meta.url));

const nothing: Hook = () => undefined;
const TRACING = ["useBefore", "useAfter", "storeBefore", "storeAfter"];

const servedOf = (weave: string, hooksByName: ReadonlyMap<string, Hook>) =>
  servedApplicationOf(weave, memoryBrokerOf(), MEMORY, () => undefined, {
    hooksByName,
    hooksByPart: new Map(),
  });

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

/** The tasks with one more line under the resource, written to a folder of their own. */
const tasksWith = (line: string, contractOf = (contract: string) => contract): string => {
  const folder = mkdtempSync(join(tmpdir(), "hooks-"));
  writeFileSync(join(folder, "openapi.yaml"), contractOf(readFileSync(join(TASKS, "openapi.yaml"), "utf8")));
  writeFileSync(
    join(folder, "weave.yaml"),
    `${readFileSync(join(TASKS, "weave.yaml"), "utf8")}    ${line}\n`,
  );
  return join(folder, "weave.yaml");
};

describe("the hooks of handwritten code", () => {
  it("names a hook that no code registers, as Java's weaver does", async () => {
    await assert.rejects(
      servedOf(HOOKS, new Map([["storeAfter", nothing]])),
      /- \/tasks: hook 'useBefore' is not registered, known are \[storeAfter\]\n/,
    );
  });
  it("names the problems of each resource in Java's order: its hooks, then its properties", async () => {
    const withNothing = (contract: string) =>
      contract.replace("        title: {", '        nothing: { type: "null" }\n        title: {');
    await assert.rejects(
      servedOf(tasksWith("hooks: { usecase.beforeCreate: missing }", withNothing), new Map()),
      /:\n- \/tasks: hook 'missing' is not registered, known are \[\]\n- \/tasks: property 'nothing' is not a string/,
    );
  });
  it("names a hook that is a rule and code at once", async () => {
    await assert.rejects(
      servedOf(SHOP_FLOW, new Map([["limitDuration", nothing]])),
      /\/contracts: hook 'limitDuration' has a rule binding and a registered hook/,
    );
  });
  it("refuses a hook of the driving adapter, which this build does not run yet", async () => {
    await assert.rejects(
      servedOf(tasksWith("hooks: { driving.beforeCreate: told }"), new Map([["told", nothing]])),
      /cannot serve this yet:\n- \/tasks: the hook 'told' at driving.beforeCreate$/,
    );
  });
  it("ends the call with the problem that a hook throws, before the store writes", async () => {
    const refusing: Hook = () => {
      throw new Problem(HttpStatus.unprocessableContent, "Not today");
    };
    const hooksByName = new Map(TRACING.map((name) => [name, name === "useBefore" ? refusing : nothing]));
    const endpoint = endpointOf((await servedOf(HOOKS, hooksByName)).servedByPath);
    const created = await endpoint(requestOf("POST", "/tasks", '{"title":"First"}'));
    assert.equal(created.status, HttpStatus.unprocessableContent);
    assert.match(bodyTextOf(created), /Not today/);
  });
});

describe("codeOf", () => {
  it("reads the hooks that a module exports by name", async () => {
    assert.deepEqual([...(await codeOf([join(CODE, "hooks.ts")])).hooksByName.keys()], ["told"]);
  });
  it("refuses a module whose hooks are no object, or name something that is no function", async () => {
    await assert.rejects(
      codeOf([join(CODE, "not-object.ts")]),
      /the export hooks must be an object of functions/,
    );
    await assert.rejects(codeOf([join(CODE, "none.ts")]), /the export hooks must be an object of functions/);
    await assert.rejects(codeOf([join(CODE, "not-function.ts")]), /the hook told must be a function/);
  });
  it("gives no hooks when no module is named", async () => {
    assert.equal((await codeOf([])).hooksByName.size, 0);
  });
  it("keeps the hooks of a part apart from those of the outermost file", async () => {
    const code = await codeOf([`lending.library=${join(CODE, "hooks.ts")}`]);
    assert.equal(code.hooksByName.size, 0);
    assert.deepEqual([...(code.hooksByPart.get("lending.library")?.keys() ?? [])], ["told"]);
  });
});

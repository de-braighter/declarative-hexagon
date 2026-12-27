import assert from "node:assert/strict";
import { mkdtempSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import type { JsonObject } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { type Hook, HttpStatus } from "@de-braighter/hexagon-flow";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { bodyTextOf, type Endpoint, endpointOf } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { servedApplicationOf } from "../src/weave.ts";

const MANAGED = fileURLToPath(new URL("../../../conformance/http/fixtures/managed/", import.meta.url));
const RULES_OF_NOTES = "      usecase.beforeCreate: doubled\n";

const doNothing: Hook = () => undefined;

/** The notes of the shared fixture with the hook `meddle` before each write of the store. */
const endpointWith = async (meddle: Hook, afterUpdate: Hook = doNothing): Promise<Endpoint> => {
  const folder = mkdtempSync(join(tmpdir(), "managed-"));
  for (const name of ["openapi.yaml", "rules.yaml"]) {
    writeFileSync(join(folder, name), readFileSync(join(MANAGED, name), "utf8"));
  }
  const weave = readFileSync(join(MANAGED, "weave.yaml"), "utf8");
  const hooks =
    "      driven.beforeCreate: meddle\n      driven.beforeUpdate: meddle\n      driven.afterUpdate: afterUpdate\n";
  writeFileSync(join(folder, "weave.yaml"), weave.replace(RULES_OF_NOTES, RULES_OF_NOTES + hooks));
  const code = { hooksByName: new Map(Object.entries({ meddle, afterUpdate })), hooksByPart: new Map() };
  const served = await servedApplicationOf(
    diskFileOf(join(folder, "weave.yaml")),
    memoryBrokerOf(),
    { kind: DatabaseKind.memory },
    () => undefined,
    code,
  );
  return endpointOf(served.servedByPath);
};

const send = async (endpoint: Endpoint, method: string, path: string, body = "") => {
  const answer = await endpoint({
    method,
    path,
    headers: new Map([["content-type", "application/json"]]),
    body: new TextEncoder().encode(body),
  });
  return { status: answer.status, text: bodyTextOf(answer) };
};

const NOTE = '{"title":"First","amount":5}';

/** As ManagedOutputRuntimeTest of the Java build. */
describe("the values that a rule gives", () => {
  it("are refused once a hook of the store has changed one of them, on every write", async () => {
    let changed: JsonObject = { double: 999 };
    const endpoint = await endpointWith((call) => {
      call.input = { ...(call.input as JsonObject), ...changed };
    });
    const refused = await send(endpoint, "POST", "/notes", NOTE);
    assert.equal(refused.status, HttpStatus.conflict);
    assert.match(refused.text, /An approved value changed before the write/);

    changed = {};
    const created = await send(endpoint, "POST", "/notes", NOTE);
    assert.equal(created.status, HttpStatus.created);
    const path = `/notes/${JSON.parse(created.text).id}`;
    for (const change of [{ double: 999 }, { said: "forged" }, { title: "Another" }, { id: "another" }]) {
      changed = change;
      assert.equal((await send(endpoint, "PUT", path, NOTE)).status, HttpStatus.conflict);
    }
    changed = { double: 999 };
    assert.equal((await send(endpoint, "POST", `${path}/close`)).status, HttpStatus.conflict);
    assert.equal(JSON.parse((await send(endpoint, "GET", path)).text).double, 10);

    // What no rule has read is the hook's to change.
    changed = { amount: 7 };
    const updated = await send(endpoint, "PUT", path, NOTE);
    assert.deepEqual([updated.status, JSON.parse(updated.text).amount], [HttpStatus.ok, 7]);
  });
});

describe("the values that a rule gives, beside other code and other calls", () => {
  it("are answered by an action as the hooks after the store leave them", async () => {
    const endpoint = await endpointWith(doNothing, (call) => {
      call.output = { ...(call.output as JsonObject), title: "From the hook" };
    });
    const { id } = JSON.parse((await send(endpoint, "POST", "/notes", NOTE)).text);
    const closed = await send(endpoint, "POST", `/notes/${id}/close`);
    assert.equal(JSON.parse(closed.text).title, "From the hook");
  });

  it("are not written on an item that another call has changed in between", async () => {
    let meanwhile: (() => Promise<unknown>) | undefined;
    const endpoint = await endpointWith(async () => {
      const change = meanwhile;
      meanwhile = undefined;
      await change?.();
    });
    const { id } = JSON.parse((await send(endpoint, "POST", "/notes", NOTE)).text);
    const concurrent = () => send(endpoint, "PUT", `/notes/${id}`, '{"title":"Concurrent","amount":9}');
    for (const [method, path, body] of [
      ["PUT", `/notes/${id}`, NOTE],
      ["POST", `/notes/${id}/close`, ""],
    ] as const) {
      meanwhile = concurrent;
      assert.equal((await send(endpoint, method, path, body)).status, HttpStatus.conflict);
      const kept = JSON.parse((await send(endpoint, "GET", `/notes/${id}`)).text);
      assert.deepEqual([kept.title, kept.status, kept.double], ["Concurrent", "open", 10]);
    }
  });
});
